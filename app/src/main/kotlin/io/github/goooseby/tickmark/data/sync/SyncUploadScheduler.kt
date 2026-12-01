package io.github.goooseby.tickmark.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.await
import io.github.goooseby.tickmark.worker.SyncWorker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

internal class SyncUploadScheduler(private val context: Context) {
    private val mutex = Mutex()

    suspend fun enqueue() = mutex.withLock {
        val work = WorkManager.getInstance(context)
        val name = "sync-immediate"
        // Queued work will read the latest database state. A running upload may already
        // have taken its snapshot, so leave it one follow-up.
        if (work.getWorkInfosForUniqueWorkFlow(name).first().any {
            it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED
        }) return@withLock
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(2, TimeUnit.SECONDS)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
            .build()
        work.enqueueUniqueWork(name, ExistingWorkPolicy.APPEND_OR_REPLACE, request).await()
        Unit
    }
}
