package com.ladelpueblo.organizada.data.google

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val ABOUT_URL = "https://www.googleapis.com/drive/v3/about?fields=user(emailAddress)"
private const val TIMEOUT_MILLIS = 15_000

class DriveAccountReader : AccountReader {
    override suspend fun email(token: String): String = withContext(Dispatchers.IO) {
        val connection = URL(ABOUT_URL).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.setRequestProperty("Authorization", "Bearer $token")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw GoogleApiException(connection.responseCode)
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            JSONObject(body).getJSONObject("user").getString("emailAddress")
        } finally {
            connection.disconnect()
        }
    }
}
