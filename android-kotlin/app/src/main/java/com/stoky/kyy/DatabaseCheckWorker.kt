package com.stoky.kyy

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.stoky.kyy.data.InventoryRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DatabaseCheckAccess {
    fun repository(): InventoryRepository
}

/** Pemeriksaan diminta pengguna dan berjalan di luar UI. */
class DatabaseCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        try {
            val repo = EntryPointAccessors.fromApplication(applicationContext, DatabaseCheckAccess::class.java).repository()
            val report = repo.verifyIntegrity()
            val out = workDataOf("summary" to report.summary(), "ok" to report.ok)
            if (report.ok) Result.success(out) else Result.failure(out)
        } catch (e: Exception) { Result.failure(workDataOf("summary" to (e.message ?: "Pemeriksaan gagal."))) }
    }
}
