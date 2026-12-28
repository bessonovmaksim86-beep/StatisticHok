package ru.hockey.stats

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import ru.hockey.stats.notify.AlertWorker
import java.util.concurrent.TimeUnit

/**
 * Точка входа приложения: заводит канал уведомлений и периодическую проверку просадки.
 *
 * Проверка запускается сразу при первом старте, а дальше — по расписанию WorkManager.
 * Частота ограничена системой (не чаще ~15 минут) и может сдвигаться под режим
 * энергосбережения: для алерта о просадке это приемлемо, он привязан к завершению
 * матча, а не к точному времени.
 */
class HockeyStatsApp : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        scheduleAlertCheck()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            AlertWorker.CHANNEL_ID,
            getString(R.string.channel_alerts_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = getString(R.string.channel_alerts_desc)
        }
        manager.createNotificationChannel(channel)
    }

    private fun scheduleAlertCheck() {
        val request = PeriodicWorkRequestBuilder<AlertWorker>(6, TimeUnit.HOURS)
            .setInitialDelay(1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            AlertWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }
}