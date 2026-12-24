package com.ladelpueblo.organizada.data.google

import com.ladelpueblo.organizada.data.spreadsheet.COMPLETE_MARKER
import com.ladelpueblo.organizada.data.spreadsheet.SPREADSHEET_NAME
import com.ladelpueblo.organizada.data.spreadsheet.Spreadsheet
import com.ladelpueblo.organizada.data.spreadsheet.SpreadsheetGateway
import com.ladelpueblo.organizada.data.spreadsheet.SpreadsheetLayout
import com.ladelpueblo.organizada.data.spreadsheet.Variant
import com.ladelpueblo.organizada.data.spreadsheet.layoutRequests
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

internal const val FILES_URL = "https://www.googleapis.com/drive/v3/files"
internal const val SHEETS_URL = "https://sheets.googleapis.com/v4/spreadsheets"

private const val REPLACED_MARKER = "reemplazada"

internal enum class Kind(val marker: String, val mimeType: String) {
    FOLDER("carpeta", "application/vnd.google-apps.folder"),
    SPREADSHEET("finanzas", "application/vnd.google-apps.spreadsheet"),
}

class GoogleSpreadsheetGateway(private val http: GoogleHttp, private val variant: Variant) : SpreadsheetGateway {
    override suspend fun find(token: String) = findFile(token, Kind.SPREADSHEET)?.let(::Spreadsheet)

    override suspend fun create(token: String): Spreadsheet {
        val folder = findFile(token, Kind.FOLDER) ?: createFile(token, Kind.FOLDER, variant.folder, parent = "root")
        return Spreadsheet(createFile(token, Kind.SPREADSHEET, SPREADSHEET_NAME, parent = folder))
    }

    override suspend fun isComplete(token: String, spreadsheet: Spreadsheet): Boolean =
        http.get(token, "$SHEETS_URL/${spreadsheet.id}?fields=developerMetadata(metadataKey)")
            .optJSONArray("developerMetadata").objects()
            .any { it.optString("metadataKey") == COMPLETE_MARKER }

    override suspend fun fill(token: String, spreadsheet: Spreadsheet, layout: SpreadsheetLayout) {
        val url = "$SHEETS_URL/${spreadsheet.id}"
        val defaultSheetIds = http.get(token, "$url?fields=sheets(properties(sheetId))")
            .getJSONArray("sheets").objects()
            .map { it.getJSONObject("properties").optInt("sheetId") }
        http.post(token, "$url:batchUpdate?fields=spreadsheetId", mapOf("requests" to layoutRequests(layout, defaultSheetIds)))
    }

    override suspend fun release(token: String, spreadsheet: Spreadsheet) {
        try {
            http.patch(
                token,
                "$FILES_URL/${spreadsheet.id}?fields=id",
                mapOf("appProperties" to mapOf("organizada" to REPLACED_MARKER)),
            )
        } catch (e: GoogleApiException) {
            // Deleted for good, or no longer ours: it cannot be found either.
            if (e.status != 404 && e.status != 403) throw e
        }
    }

    /** The oldest one, so every phone picks the same if there were more than one. */
    private suspend fun findFile(token: String, kind: Kind): String? {
        val encoded = URLEncoder.encode(searchQuery(kind, variant), "UTF-8")
        return http.get(token, "$FILES_URL?q=$encoded&orderBy=createdTime&pageSize=1&fields=files(id)")
            .getJSONArray("files").objects().firstOrNull()?.getString("id")
    }

    private suspend fun createFile(token: String, kind: Kind, name: String, parent: String): String = http.post(
        token,
        "$FILES_URL?fields=id",
        mapOf("name" to name, "mimeType" to kind.mimeType, "parents" to listOf(parent), "appProperties" to markers(kind, variant)),
    ).getString("id")
}

internal fun markers(kind: Kind, variant: Variant) = mapOf("organizada" to kind.marker, "variante" to variant.marker)

internal fun searchQuery(kind: Kind, variant: Variant): String =
    (markers(kind, variant).map { (key, value) -> "appProperties has { key='$key' and value='$value' }" } + "trashed=false")
        .joinToString(" and ")

internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else List(length(), ::getJSONObject)
