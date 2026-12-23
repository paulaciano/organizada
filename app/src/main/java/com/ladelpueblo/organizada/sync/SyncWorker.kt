package com.ladelpueblo.organizada.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ladelpueblo.organizada.OrganizadaApp

fun interface SyncScheduler {
    /** As soon as there is a connection, even if the app is closed (Y2). */
    fun syncSoon()
}

class WorkManagerSyncScheduler(private val context: Context) : SyncScheduler {
    override fun syncSoon() {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        // Replacing also skips the wait of a failed attempt. A sync cut halfway is safe to repeat.
        WorkManager.getInstance(context).enqueueUniqueWork("sync", ExistingWorkPolicy.REPLACE, request)
    }
}

class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result =
        when ((applicationContext as OrganizadaApp).container.synchronizer.sync()) {
            SyncResult.DONE -> Result.success()
            SyncResult.TRY_LATER -> Result.retry()
        }
}
