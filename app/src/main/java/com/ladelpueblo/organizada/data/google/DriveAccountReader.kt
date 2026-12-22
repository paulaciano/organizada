package com.ladelpueblo.organizada.data.google

private const val ABOUT_URL = "https://www.googleapis.com/drive/v3/about?fields=user(emailAddress)"

class DriveAccountReader(private val http: GoogleHttp) : AccountReader {
    override suspend fun email(token: String): String =
        http.get(token, ABOUT_URL).getJSONObject("user").getString("emailAddress")
}
