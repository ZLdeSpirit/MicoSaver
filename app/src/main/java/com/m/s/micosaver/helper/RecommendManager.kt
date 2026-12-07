package com.m.s.micosaver.helper

import android.util.Log
import androidx.core.os.bundleOf
import com.m.s.micosaver.Constant
import com.m.s.micosaver.R
import com.m.s.micosaver.db.RecommendDataBase
import com.m.s.micosaver.db.info.RecommendBean
import com.m.s.micosaver.ex.scope
import com.m.s.micosaver.firebase.FirebaseHelper
import com.m.s.micosaver.ms
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.UUID
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

object RecommendManager {
    private const val TAG = "RecommendManager"

    private val recommendLock = Mutex()

    private val dao
        get() = RecommendDataBase.database.recommendDao()

    fun getPurchaseUserFunList(callback: (ArrayList<RecommendBean>) -> Unit) {
        scope.launch {
            val recommendations = recommendLock.withLock {
                val networkList = if (System.currentTimeMillis() - ms.data.getRecommendRequestTime() >= 1800 * 1000) {
                    Log.i(TAG, "get recommend from api")
                    requestRecommend()
                } else {
                    null
                }
                if (networkList != null) {
                    try {
                        replaceAllRecommends(networkList)
                        ms.data.setRecommendRequestTime(System.currentTimeMillis())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "save recommendations failed", e)
                    }
                    ArrayList(networkList)
                } else {
                    Log.i(TAG, "get recommend from db")
                    val cachedList = try {
                        queryRecommend()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.e(TAG, "read recommendations failed", e)
                        emptyList()
                    }
                    ArrayList(cachedList.ifEmpty { getPurchaseUserDefaultFunList() })
                }
            }
            withContext(Dispatchers.Main) {
                callback(recommendations)
            }
        }
    }

    fun queryRecommend(): List<RecommendBean> {
        return dao.queryRecommend()
    }

    suspend fun replaceAllRecommends(recommends: List<RecommendBean>) {
        dao.replaceAllRecommends(recommends)
    }

    private suspend fun requestRecommend(): List<RecommendBean>? {
        return try {
            val result = requestRecommend(
                Constant.BASE_RECOMMEND_URL, hashMapOf(
                    "SQA" to ms.packageName
                )
            )
            result.fold(::parseResponse) {
                Log.i(TAG, "recommend_req_fail: is not success")
                FirebaseHelper.logEvent("recommend_req_fail")
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e.printStackTrace()
            Log.i(TAG, "recommend_req_happen_exce: ${e.message}")
            FirebaseHelper.logEvent("recommend_req_happen_exce")
            null
        }
    }

    private suspend fun requestRecommend(
        url: String,
        headers: Map<String, String> = emptyMap(),
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val requestBuilder = Request.Builder().url(url)
            headers.forEach { (key, value) ->
                requestBuilder.addHeader(key, value)
            }

            val request = requestBuilder.build()
            val response = configOkHttpClientBuilder().build().newCall(request).execute()
            response.use {
                if (!response.isSuccessful) {
                    Result.failure(IOException("HTTP ${response.code}"))
                } else {
                    Result.success(response.body?.string() ?: "")
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun configOkHttpClientBuilder(): OkHttpClient.Builder {
        val builder = OkHttpClient.Builder()
        try {
            val trustManager = object : X509TrustManager {
                override fun checkClientTrusted(
                    chain: Array<out X509Certificate>?, authType: String?
                ) = Unit

                override fun checkServerTrusted(
                    chain: Array<out X509Certificate>?, authType: String?
                ) = Unit

                override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()

            }
            val sslContext = SSLContext.getInstance("SSL")
            val array = arrayOf(trustManager)
            val random = SecureRandom()
            sslContext.init(null, array, random)
            builder.sslSocketFactory(sslContext.socketFactory, trustManager)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        builder.hostnameVerifier { _, _ -> true }
        return builder
    }

    private fun parseResponse(body: String): List<RecommendBean>? {
        Log.i(TAG, "recommend_req_succ")
        FirebaseHelper.logEvent("recommend_req_succ")

        if (body.isEmpty()) {
            Log.i(TAG, "recommend_req_fail: body is null")
            FirebaseHelper.logEvent("recommend_req_fail_body_null")
            return null
        }
        Log.i(TAG, "parse body: $body")
        val jsonObject = JSONObject(body)
        val code = jsonObject.getInt("code")
        if (code != 0) {
            FirebaseHelper.logEvent(
                "recom_parse_fail_code_not_0", bundleOf(
                    "code" to code
                )
            )
            return null
        }
        val dataArray = jsonObject.getJSONArray("data")
        if (dataArray.length() == 0) {
            FirebaseHelper.logEvent("recom_parse_data_empty")
            return null
        }
        return parseRecommend(dataArray)
    }

    private fun parseRecommend(dataArray: JSONArray): ArrayList<RecommendBean> {
        val recommendList = ArrayList<RecommendBean>()
        for (i in 0 until dataArray.length()) {
            val data = dataArray.getJSONObject(i)
            val parseUrl = data.getString("or_url")
            val downloadUrl = data.getString("url")
            val coverPath = data.getString("img")
            val videoDescription = data.getString("title")
            val author = data.optString("author")
            val avatar = data.optString("avatar")
            val likeCount = data.optInt("like_count")
            val topics = data.optJSONArray("topics") ?: JSONArray()
            val topicStr = if (topics.length() > 0) {
                val topicList = ArrayList<String>()
                for (j in 0 until topics.length()) {
                    val topic = topics.getString(j)
                    topicList.add(topic)
                }
                topicList.joinToString(",")
            } else {
                ""
            }
            val videoStr = data.optJSONArray("videos")?.toString() ?: ""
            val audioStr = data.optJSONObject("audio")?.optString("url") ?: ""
            val recommend = RecommendBean(
                UUID.randomUUID().toString(),
                parseUrl,
                downloadUrl,
                coverPath,
                avatar,
                videoDescription,
                author,
                "$likeCount",
                topicStr
            )
            recommend.videoDuration = data.optLong("duration") * 1000
            recommend.videos = videoStr
            recommend.audio = audioStr
            recommendList.add(recommend)
        }
        return recommendList
    }

    private fun getPurchaseUserDefaultFunList(): ArrayList<RecommendBean> {
        return ms.resources.openRawResource(R.raw.ms_default_recommendations).bufferedReader().use {
            parseRecommend(JSONArray(it.readText()))
        }
    }
}
