package com.m.s.micosaver.helper

import androidx.annotation.MainThread
import com.m.s.micosaver.R
import com.m.s.micosaver.ms

internal object RecommendationMessageContent {
    private val messages = listOf(
        R.string.ms_msg_desc1927 to R.string.ms_msg_act1927,
        R.string.ms_msg_desc1928 to R.string.ms_msg_act1928,
        R.string.ms_msg_desc1929 to R.string.ms_msg_act1929,
        R.string.ms_msg_desc1930 to R.string.ms_msg_act1930,
        R.string.ms_msg_desc1931 to R.string.ms_msg_act1931,
        R.string.ms_msg_desc1932 to R.string.ms_msg_act1932,
        R.string.ms_msg_desc1933 to R.string.ms_msg_act1933,
        R.string.ms_msg_desc1934 to R.string.ms_msg_act1934,
        R.string.ms_msg_desc1935 to R.string.ms_msg_act1935,
        R.string.ms_msg_desc1936 to R.string.ms_msg_act1936,
        R.string.ms_msg_desc1937 to R.string.ms_msg_act1937,
        R.string.ms_msg_desc1938 to R.string.ms_msg_act1938,
        R.string.ms_msg_desc1939 to R.string.ms_msg_act1939,
        R.string.ms_msg_desc1940 to R.string.ms_msg_act1940,
        R.string.ms_msg_desc1941 to R.string.ms_msg_act1941,
        R.string.ms_msg_desc1942 to R.string.ms_msg_act1942,
        R.string.ms_msg_desc1943 to R.string.ms_msg_act1943,
        R.string.ms_msg_desc1944 to R.string.ms_msg_act1944,
        R.string.ms_msg_desc1945 to R.string.ms_msg_act1945,
        R.string.ms_msg_desc1946 to R.string.ms_msg_act1946,
        R.string.ms_msg_desc1947 to R.string.ms_msg_act1947,
        R.string.ms_msg_desc1948 to R.string.ms_msg_act1948,
        R.string.ms_msg_desc1949 to R.string.ms_msg_act1949,
        R.string.ms_msg_desc1950 to R.string.ms_msg_act1950,
        R.string.ms_msg_desc1951 to R.string.ms_msg_act1951,
        R.string.ms_msg_desc1952 to R.string.ms_msg_act1952,
        R.string.ms_msg_desc1953 to R.string.ms_msg_act1953,
        R.string.ms_msg_desc1954 to R.string.ms_msg_act1954,
        R.string.ms_msg_desc1955 to R.string.ms_msg_act1955,
        R.string.ms_msg_desc1956 to R.string.ms_msg_act1956,
        R.string.ms_msg_desc1957 to R.string.ms_msg_act1957,
        R.string.ms_msg_desc1958 to R.string.ms_msg_act1958,
        R.string.ms_msg_desc1959 to R.string.ms_msg_act1959,
        R.string.ms_msg_desc1960 to R.string.ms_msg_act1960,
        R.string.ms_msg_desc1961 to R.string.ms_msg_act1961,
        R.string.ms_msg_desc1962 to R.string.ms_msg_act1962,
        R.string.ms_msg_desc1963 to R.string.ms_msg_act1963,
        R.string.ms_msg_desc1964 to R.string.ms_msg_act1964,
        R.string.ms_msg_desc1965 to R.string.ms_msg_act1965,
        R.string.ms_msg_desc1966 to R.string.ms_msg_act1966,
        R.string.ms_msg_desc1967 to R.string.ms_msg_act1967,
        R.string.ms_msg_desc1968 to R.string.ms_msg_act1968,
        R.string.ms_msg_desc1969 to R.string.ms_msg_act1969,
        R.string.ms_msg_desc1970 to R.string.ms_msg_act1970,
        R.string.ms_msg_desc1971 to R.string.ms_msg_act1971,
        R.string.ms_msg_desc1972 to R.string.ms_msg_act1972,
        R.string.ms_msg_desc1973 to R.string.ms_msg_act1973,
        R.string.ms_msg_desc1974 to R.string.ms_msg_act1974,
        R.string.ms_msg_desc1975 to R.string.ms_msg_act1975,
        R.string.ms_msg_desc1976 to R.string.ms_msg_act1976,
        R.string.ms_msg_desc1977 to R.string.ms_msg_act1977,
        R.string.ms_msg_desc1978 to R.string.ms_msg_act1978,
        R.string.ms_msg_desc1979 to R.string.ms_msg_act1979,
    )

    @MainThread
    fun next(): Message {
        val index = ms.data.msgContentIndex.coerceAtLeast(0) % messages.size
        val (title, action) = messages[index]
        ms.data.msgContentIndex = index + 1
        return Message(ms.getString(title), ms.getString(action))
    }

    data class Message(val title: String, val action: String)
}
