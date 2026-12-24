package com.ladelpueblo.organizada

import android.app.Application
import android.content.Context
import android.util.Log
import com.ladelpueblo.organizada.data.google.AccountReader
import com.ladelpueblo.organizada.data.google.DriveAccountReader
import com.ladelpueblo.organizada.data.google.DriveAuthorizer
import com.ladelpueblo.organizada.data.google.GoogleAccess
import com.ladelpueblo.organizada.data.google.GoogleSheetTables
import com.ladelpueblo.organizada.data.google.GoogleSpreadsheetGateway
import com.ladelpueblo.organizada.data.google.UrlConnectionGoogleHttp
import com.ladelpueblo.organizada.data.local.openLocalDatabase
import com.ladelpueblo.organizada.data.spreadsheet.SpreadsheetBootstrap
import com.ladelpueblo.organizada.data.spreadsheet.Variant
import com.ladelpueblo.organizada.data.spreadsheet.newSpreadsheetLayout
import com.ladelpueblo.organizada.sync.SyncScheduler
import com.ladelpueblo.organizada.sync.Synchronizer
import com.ladelpueblo.organizada.sync.WorkManagerSyncScheduler
import java.time.YearMonth

class OrganizadaApp : Application() {
    val container by lazy { AppContainer(this) }
}

/** What the whole app shares. It outlives the screens. */
class AppContainer(context: Context) {
    private val http = UrlConnectionGoogleHttp()
    private val variant = if (BuildConfig.DEBUG) Variant.DEVELOPMENT else Variant.REAL

    val database = openLocalDatabase(context)
    val access: GoogleAccess = DriveAuthorizer(context)
    val accounts: AccountReader = DriveAccountReader(http)

    // Shared, so reopening the screen while a spreadsheet is being created waits for it (A2).
    val bootstrap = SpreadsheetBootstrap(GoogleSpreadsheetGateway(http, variant)) { newSpreadsheetLayout(YearMonth.now()) }

    val syncScheduler: SyncScheduler = WorkManagerSyncScheduler(context)
    val synchronizer = Synchronizer(access, GoogleSheetTables(http), database, logFailure = { logFailure("Sync", it) })

    fun logFailure(where: String, failure: Exception) {
        if (BuildConfig.DEBUG) Log.w(where, "Failed", failure)
    }
}
