package com.blacksingularities.opencall.call

import com.blacksingularities.opencall.reminders.CallbackReminders
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telecom.TelecomManager
import android.text.format.DateFormat
import com.blacksingularities.opencall.data.BlockRepo
import com.blacksingularities.opencall.data.CallKind
import com.blacksingularities.opencall.data.CallLogRepo
import com.blacksingularities.opencall.data.ContactsRepo
import com.blacksingularities.opencall.data.SettingsStore
import java.util.Date

/** Akcje z powiadomień: odrzuć, rozłącz, oddzwoń, nieodebrane obejrzane. */
class CallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_DECLINE -> CallManager.snapshot().firstOrNull { it.ringing }?.let { CallManager.reject(it.call) }
            ACTION_HANGUP -> CallManager.primary()?.let { CallManager.hangup(it.call) }
            ACTION_CALL_BACK -> {
                CallNotifications.cancelMissed(context)
                val number = intent.getStringExtra(EXTRA_NUMBER) ?: return
                CallbackReminders.cancel(context, number)
                Dialer.call(context, number, SettingsStore(context).load().defaultSim)
            }
            ACTION_AI_BLOCK -> {
                val number = intent.getStringExtra(EXTRA_NUMBER) ?: return
                context.getSystemService(NotificationManager::class.java)?.cancel(intent.getIntExtra(EXTRA_NOTIFICATION, 0))
                val pending = goAsync()
                Thread {
                    runCatching { BlockRepo(context).block(number) }
                    pending.finish()
                }.start()
            }
            ACTION_MISSED_SEEN -> {
                val pending = goAsync()
                Thread {
                    runCatching { CallLogRepo(context).markMissedSeen() }
                    pending.finish()
                }.start()
            }
        }
    }

    companion object {
        const val ACTION_DECLINE = "com.blacksingularities.opencall.DECLINE"
        const val ACTION_HANGUP = "com.blacksingularities.opencall.HANGUP"
        const val ACTION_CALL_BACK = "com.blacksingularities.opencall.CALL_BACK"
        const val ACTION_MISSED_SEEN = "com.blacksingularities.opencall.MISSED_SEEN"
        const val ACTION_AI_BLOCK = "com.blacksingularities.opencall.AI_BLOCK"
        const val EXTRA_NUMBER = "number"
        const val EXTRA_NOTIFICATION = "notification"
    }
}

/**
 * Telecom prosi domyślną aplikację telefonu o pokazanie powiadomienia o nieodebranych
 * (systemowe wtedy się nie pojawia). Liczba 0 = użytkownik je obejrzał – chowamy.
 */
class MissedCallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelecomManager.ACTION_SHOW_MISSED_CALLS_NOTIFICATION) return
        val count = intent.getIntExtra(TelecomManager.EXTRA_NOTIFICATION_COUNT, 0)
        if (count <= 0) {
            CallNotifications.cancelMissed(context)
            return
        }
        val number = intent.getStringExtra(TelecomManager.EXTRA_NOTIFICATION_PHONE_NUMBER)
        val pending = goAsync()
        Thread {
            val name = runCatching { ContactsRepo(context).lookup(number)?.name }.getOrNull()
            val recent = if (count > 1) runCatching { recentMissed(context, count) }.getOrDefault(emptyList()) else emptyList()
            CallNotifications.missed(context, count, number, name, recent)
            pending.finish()
        }.start()
    }

    /** Nowe nieodebrane z rejestru, najnowsze na górze (tyle, ile mieści rozwinięte powiadomienie). */
    private fun recentMissed(context: Context, count: Int): List<CallNotifications.Missed> {
        val contacts = ContactsRepo(context)
        val format = DateFormat.getTimeFormat(context)
        return CallLogRepo(context).load(limit = 200)
            .filter { it.kind == CallKind.MISSED && it.isNew }
            .take(minOf(count, 8))
            .map { e ->
                val number = if (e.hidden) "" else e.number
                val name = number.takeIf { it.isNotBlank() }?.let { contacts.lookup(it)?.name ?: e.name }
                CallNotifications.Missed(number, name, format.format(Date(e.date)))
            }
    }
}
