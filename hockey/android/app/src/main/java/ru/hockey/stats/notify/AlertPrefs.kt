package ru.hockey.stats.notify

import android.content.Context
import androidx.work.WorkManager

/**
 * Настройки алертов: какой метод и чемпионат следить, и какие рынки уже оповещены.
 *
 * Отдельный класс, а не поля в [AlertWorker]: выбор делает интерфейс, а Worker только
 * читает его. Так метод остаётся тем же и после перезапуска приложения.
 */
class AlertPrefs(private val context: Context) {

    private val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Чемпионат, за которым следим; null — проверка ещё не настраивалась. */
    var league: String?
        get() = prefs.getString(KEY_LEAGUE, null)
        set(value) = prefs.edit().putString(KEY_LEAGUE, value).apply()

    /** Метод, за которым следим. */
    var method: String?
        get() = prefs.getString(KEY_METHOD, null)
        set(value) = prefs.edit().putString(KEY_METHOD, value).apply()

    fun isNotified(key: String) = prefs.getStringSet(KEY_NOTIFIED, emptySet()).orEmpty().contains(key)

    fun markNotified(key: String) {
        val set = prefs.getStringSet(KEY_NOTIFIED, emptySet()).orEmpty().plus(key)
        prefs.edit().putStringSet(KEY_NOTIFIED, set).apply()
    }

    /**
     * Сброс отметок: вызывается, когда порог не пройден, чтобы сообщение пришло снова
     * после новой серии.
     */
    fun clearNotified() = prefs.edit().remove(KEY_NOTIFIED).apply()

    /**
     * Перезапуск проверки после смены метода: старое расписание могло остаться
     * привязанным к предыдущему выбору.
     */
    fun reschedule() {
        WorkManager.getInstance(context).cancelUniqueWork(AlertWorker.WORK_NAME)
    }

    private companion object {
        const val FILE = "alert_prefs"
        const val KEY_LEAGUE = "league"
        const val KEY_METHOD = "method"
        const val KEY_NOTIFIED = "notified"
    }
}