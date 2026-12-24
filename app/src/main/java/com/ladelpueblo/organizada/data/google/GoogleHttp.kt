package com.ladelpueblo.organizada.data.google

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val TIMEOUT_MILLIS = 30_000

class GoogleApiException(val status: Int, detail: String = "") : Exception("Google API answered $status $detail") {
    val isTokenRejected get() = status == 401

    /** Too many requests, or a failure on Google's side. */
    val isTemporary get() = status == 429 || status >= 500
}

/** Requests are built from plain maps and lists, so they can be checked without Android. */
interface GoogleHttp {
    suspend fun get(token: String, url: String): JSONObject

    suspend fun post(token: String, url: String, body: Map<String, Any>): JSONObject

    suspend fun patch(token: String, url: String, body: Map<String, Any>): JSONObject
}

class UrlConnectionGoogleHttp : GoogleHttp {
    override suspend fun get(token: String, url: String): JSONObject = call(token, "GET", url, body = null)

    override suspend fun post(token: String, url: String, body: Map<String, Any>): JSONObject =
        call(token, "POST", url, body)

    override suspend fun patch(token: String, url: String, body: Map<String, Any>): JSONObject =
        call(token, "PATCH", url, body)

    private suspend fun call(token: String, method: String, url: String, body: Map<String, Any>?) = withContext(Dispatchers.IO) {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(JSONObject(body).toString().toByteArray()) }
            }
            val status = connection.responseCode
            if (status != HttpURLConnection.HTTP_OK) {
                throw GoogleApiException(status, connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty())
            }
            JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }
}
