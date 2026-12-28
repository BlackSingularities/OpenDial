package com.blacksingularities.opencall.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import com.blacksingularities.opencall.MainActivity
import com.blacksingularities.opencall.R
import com.blacksingularities.opencall.call.CallActionReceiver
import com.blacksingularities.opencall.data.PhoneText
import com.blacksingularities.opencall.i18n.tr
import java.util.Calendar
import org.json.JSONArray
import org.json.JSONObject

/** Zaplanowane przypomnienie „oddzwoń później”. */
data class Callback(val number: String, val name: String?, val at: Long)

/**
 * „Oddzwoń później”: powiadomienie o wybranej porze. Jeden budzik na najbliższe przypomnienie, bez
 * uprawnienia do dokładnych alarmów – w uśpionym telefonie może spóźnić się o kilka minut. Budzik ginie
 * przy restarcie i aktualizacji, więc [schedule] ustawia go od nowa przy każdym starcie aplikacji.
 */
object CallbackReminders {
    private const val CHANNEL = "call_back"
    private const val PREFS = "opendial_callbacks"
    private const val KEY = "list"
    private const val HOUR = 3_600_000L

    /** Pory do wyboru w menu połączenia. */
    fun choices(now: Long = System.currentTimeMillis()): List<Pair<String, Long>> = listOf(
        tr("Za 15 minut") to now + HOUR / 4,
        tr("Za godzinę") to now + HOUR,
        tr("Za 3 godziny") to now + 3 * HOUR,
        tr("Jutro o 9:00") to tomorrowMorning(now),
    )

    fun tomorrowMorning(now: Long): Long = Calendar.getInstance().apply {
        timeInMillis = now
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 9)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): List<Callback> = decode(prefs(context).getString(KEY, null))

    fun decode(raw: String?): List<Callback> = runCatching {
        val a = JSONArray(raw ?: "[]")
        (0 until a.length()).map { a.getJSONObject(it) }.map { Callback(it.getString("number"), it.optString("name").ifBlank { null }, it.getLong("at")) }
    }.getOrDefault(emptyList())

    fun encode(list: List<Callback>): String =
        JSONArray(list.map { JSONObject().put("number", it.number).put("name", it.name ?: "").put("at", it.at) }).toString()

    @Synchronized
    private fun change(context: Context, t: (List<Callback>) -> List<Callback>) {
        prefs(context).edit().putString(KEY, encode(t(load(context)).sortedBy { it.at })).apply()
        schedule(context)
    }

    /** Jedno przypomnienie na numer – nowe zastępuje poprzednie. */
    fun set(context: Context, c: Callback) = change(context) { list -> list.filterNot { PhoneText.sameNumber(it.number, c.number) } + c }

    /** Usuwa przypomnienie (np. po oddzwonieniu) razem z pokazanym już powiadomieniem. */
    fun cancel(context: Context, number: String) {
        context.getSystemService(NotificationManager::class.java)?.cancel(notificationId(number))
        if (load(context).any { PhoneText.sameNumber(it.number, number) }) {
            change(context) { list -> list.filterNot { PhoneText.sameNumber(it.number, number) } }
        }
    }

    fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = PendingIntent.getBroadcast(
            context, 40, Intent(context, CallbackReceiver::class.java).setAction(CallbackReceiver.ACTION_DUE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val next = load(context).minOfOrNull { it.at }
        if (next == null) am.cancel(pi) else runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, pi) }
    }

    /** Pokazuje przypomnienia, których pora minęła, i ustawia budzik na następne. */
    fun fire(context: Context) {
        val now = System.currentTimeMillis()
        val due = load(context).filter { it.at <= now + 1000 }
        due.forEach { notify(context, it) }
        change(context) { it - due.toSet() }
    }

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun notificationId(number: String) = 10_000 + (PhoneText.key(number).hashCode() and 0xFFF)

    private fun notify(context: Context, c: Callback) {
        if (!canNotify(context)) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, tr("Przypomnienia o oddzwonieniu"), NotificationManager.IMPORTANCE_HIGH))
        val id = notificationId(c.number)
        val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val pretty = PhoneText.pretty(c.number)
        val open = PendingIntent.getActivity(
            context, id,
            Intent(context, MainActivity::class.java).setAction(Intent.ACTION_DIAL).setData(Uri.fromParts("tel", c.number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            flags,
        )
        val call = PendingIntent.getBroadcast(
            context, id,
            Intent(context, CallActionReceiver::class.java).setAction(CallActionReceiver.ACTION_CALL_BACK).putExtra(CallActionReceiver.EXTRA_NUMBER, c.number),
            flags,
        )
        val later = PendingIntent.getBroadcast(
            context, id,
            Intent(context, CallbackReceiver::class.java).setAction(CallbackReceiver.ACTION_LATER)
                .putExtra(CallbackReceiver.EXTRA_NUMBER, c.number).putExtra(CallbackReceiver.EXTRA_NAME, c.name),
            flags,
        )
        val n = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(tr("Oddzwoń: {0}", c.name ?: pretty))
            .setContentText(pretty)
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setShowWhen(true)
            .addAction(Notification.Action.Builder(null, tr("Zadzwoń"), call).build())
            .addAction(Notification.Action.Builder(null, tr("Za godzinę"), later).build())
            .build()
        runCatching { nm.notify(id, n) }
    }

    internal fun later(context: Context, number: String, name: String?) {
        context.getSystemService(NotificationManager::class.java)?.cancel(notificationId(number))
        set(context, Callback(number, name, System.currentTimeMillis() + HOUR))
    }
}

/** Pora przypomnienia, „Za godzinę” z powiadomienia i start telefonu (budzik ustawia wtedy sama aplikacja). */
class CallbackReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_DUE -> CallbackReminders.fire(context)
            ACTION_LATER -> intent.getStringExtra(EXTRA_NUMBER)?.let { CallbackReminders.later(context, it, intent.getStringExtra(EXTRA_NAME)) }
            Intent.ACTION_BOOT_COMPLETED -> CallbackReminders.schedule(context)
        }
    }

    companion object {
        const val ACTION_DUE = "com.blacksingularities.opencall.CALLBACK_DUE"
        const val ACTION_LATER = "com.blacksingularities.opencall.CALLBACK_LATER"
        const val EXTRA_NUMBER = "number"
        const val EXTRA_NAME = "name"
    }
}
