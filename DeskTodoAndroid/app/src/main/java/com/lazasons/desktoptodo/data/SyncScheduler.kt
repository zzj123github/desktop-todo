package com.lazasons.desktoptodo.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        return try {
            SyncClient(applicationContext).syncOnce()
            Result.success()
        } catch (error: Exception) {
            SyncConfig.rememberError(applicationContext, error.message ?: "同步失败")
            Result.retry()
        }
    }
}

object SyncScheduler {
    fun install(context: Context) {
        val periodic = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "desk-sync",
            ExistingPeriodicWorkPolicy.UPDATE,
            periodic,
        )
    }

    fun poke(context: Context) {
        if (SyncConfig.load(context) == null) return
        val once = OneTimeWorkRequestBuilder<SyncWorker>()
            .setInitialDelay(2, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            "desk-sync-soon",
            ExistingWorkPolicy.REPLACE,
            once,
        )
    }
}
