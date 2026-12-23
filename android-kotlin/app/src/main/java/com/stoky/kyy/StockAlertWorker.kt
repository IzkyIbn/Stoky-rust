package com.stoky.kyy

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StockAlertScheduler @Inject constructor(@ApplicationContext private val context: Context, private val preferences: ThemePreferences) {
    suspend fun setEnabled(enabled: Boolean) {
        preferences.setAlerts(enabled)
        val work = WorkManager.getInstance(context)
        if (enabled) work.enqueueUniquePeriodicWork("stock-alerts", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<StockAlertWorker>(24, TimeUnit.HOURS).build())
        else work.cancelUniqueWork("stock-alerts")
    }
}

class StockAlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val access = dagger.hilt.android.EntryPointAccessors.fromApplication(applicationContext, AlertAccess::class.java)
        if (!access.preferences().alerts.first()) return Result.success()
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(applicationContext,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return Result.success()
        if (!NotificationManagerCompat.from(applicationContext).areNotificationsEnabled()) return Result.success()
        val count = access.database().dao().products().count { it.active && it.qty <= it.minQty }
        if (count == 0) return Result.success()
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("stock", "Pengingat stok", NotificationManager.IMPORTANCE_DEFAULT))
        val intent = PendingIntent.getActivity(applicationContext, 0, Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(applicationContext, "stock")
            .setSmallIcon(R.drawable.ic_stock_notification).setContentTitle("Stok perlu diperiksa")
            .setContentText("$count barang berada pada atau di bawah batas minimum.")
            .setContentIntent(intent).setAutoCancel(true).build()
        manager.notify(1001, notification)
        return Result.success()
    }
}

@dagger.hilt.EntryPoint
@dagger.hilt.InstallIn(dagger.hilt.components.SingletonComponent::class)
interface AlertAccess {
    fun preferences(): ThemePreferences
    fun database(): com.stoky.kyy.data.StokyDatabase
}
