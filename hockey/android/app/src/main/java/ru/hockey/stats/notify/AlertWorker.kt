package ru.hockey.stats.notify

import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import ru.hockey.stats.R
import ru.hockey.stats.alert.DrawdownAlerts
import ru.hockey.stats.data.db.AppDatabase
import ru.hockey.stats.feed.BetCityFeed
import ru.hockey.stats.feed.MarathonFeed

/**
 * Периодическая проверка просадки: показывает уведомление, если у выбранного метода
 * текущая серия непопаданий достигла максимума или отстала от него на одну.
 *
 * Метод и чемпионат берутся из [AlertPrefs] — это тот же выбор, что сделан в интерфейсе,
 * поэтому уведомление относится к методу, который пользователь смотрит.
 *
 * Already-notified рынки запоминаются: серия не меняется между проверками, и без
 * этого фильтра одно и то же сообщение приходило бы каждые шесть часов.
 */
class AlertWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val db = AppDatabase.get(applicationContext)
        val prefs = AlertPrefs(applicationContext)

        val league = prefs.league ?: return Result.success()
        val method = prefs.method ?: return Result.success()

        // Котировки подтягиваются до проверки: серия считается по завершённым
        // ставкам, а свежие коэффициенты нужны для матчей, которые только выходят.
        // Отказ источника не должен мешать проверке по уже имеющимся данным.
        try {
            BetCityFeed.refresh(applicationContext)
        } catch (_: Exception) {
        }
        try {
            MarathonFeed.refresh(applicationContext)
        } catch (_: Exception) {
        }

        val alerts = DrawdownAlerts.forMethod(db, league, method)
        if (alerts.isEmpty()) {
            // Порог пройден не был — сбрасываем отметки, чтобы после новой серии
            // сообщение пришло снова.
            prefs.clearNotified()
            return Result.success()
        }

        val manager = applicationContext
            .getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        var shown = 0
        alerts.forEach { alert ->
            val key = "${alert.method}|${alert.bet}|${alert.currentStreak}|${alert.maxStreak}"
            if (prefs.isNotified(key)) return@forEach

            val match = alert.matches.firstOrNull()
            val title = if (match != null) {
                "Матч: ${match.home} — ${match.away}"
            } else {
                applicationContext.getString(R.string.app_name)
            }
            val text = DrawdownAlerts.notificationText(alert)

            val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .build()

            manager.notify(NOTIFICATION_ID + shown, notification)
            prefs.markNotified(key)
            shown++
        }
        return Result.success()
    }

    companion object {
        const val WORK_NAME = "drawdown-alert-check"
        const val CHANNEL_ID = "drawdown_alerts"
        private const val NOTIFICATION_ID = 1000
    }
}