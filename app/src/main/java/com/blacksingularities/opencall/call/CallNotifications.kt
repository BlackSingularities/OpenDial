package com.blacksingularities.opencall.call

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import com.blacksingularities.opencall.MainActivity
import com.blacksingularities.opencall.R
import com.blacksingularities.opencall.ai.AiRecord
import com.blacksingularities.opencall.ai.AiScreening
import com.blacksingularities.opencall.ai.AiStatus
import com.blacksingularities.opencall.ai.AiVerdict
import com.blacksingularities.opencall.data.PhoneText
import com.blacksingularities.opencall.ui.CopyActivity
import com.blacksingularities.opencall.i18n.tr

/** Powiadomienia rozmów: dzwoni (pełny ekran), trwa (powrót / rozłącz), nieodebrane i zablokowane. */
object CallNotifications {
    const val CH_INCOMING = "incoming_calls"
    const val CH_ONGOING = "ongoing_calls"
    const val CH_MISSED = "missed_calls"
    const val CH_BLOCKED = "blocked_calls"
    const val CH_AI = "ai_assistant"
    const val ID_CALL = 100
    const val ID_MISSED = 101
    const val ID_BLOCKED = 102

    private var lastKey = ""

    fun channels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CH_INCOMING, tr("Połączenia przychodzące"), NotificationManager.IMPORTANCE_HIGH).apply {
                // Dzwonek odtwarza Telecom – kanał musi być cichy, inaczej dźwięki by się nałożyły.
                setSound(null, null as AudioAttributes?)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ONGOING, tr("Trwające połączenia"), NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null as AudioAttributes?)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        nm.createNotificationChannel(NotificationChannel(CH_MISSED, tr("Nieodebrane połączenia"), NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_BLOCKED, tr("Zablokowane połączenia"), NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_AI, tr("Asystent AI"), NotificationManager.IMPORTANCE_HIGH))
    }

    private fun flags() = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    private fun action(context: Context, action: String, req: Int): PendingIntent =
        PendingIntent.getBroadcast(context, req, Intent(context, CallActionReceiver::class.java).setAction(action), flags())

    /** „Kopiuj”: kopiuje numer i otwiera okno z pełną, zaznaczalną treścią powiadomienia [id]. */
    private fun copyAction(context: Context, id: Int, text: String, numbers: List<String>): Notification.Action {
        val pi = PendingIntent.getActivity(context, id, CopyActivity.intent(context, id, text, numbers), flags())
        return Notification.Action.Builder(null, tr("Kopiuj"), pi).build()
    }

    /** Nazwa i numer w osobnych wierszach; bez nazwy sam numer. */
    private fun nameAndNumber(name: String?, number: String?): String {
        val pretty = number?.takeIf { it.isNotBlank() }?.let { PhoneText.pretty(it) }
        return listOfNotNull(name?.takeIf { it.isNotBlank() }, pretty).distinct().joinToString("\n").ifEmpty { tr("Numer prywatny") }
    }

    /** Odświeża powiadomienie bieżącego połączenia (wywoływane przy każdej zmianie stanu). */
    fun update(context: Context, silent: Boolean = false) {
        val list = CallManager.snapshot()
        val c = CallManager.primary(list)
        if (c == null) {
            cancel(context)
            return
        }
        val key = "${c.state}|${c.title}|${c.number}|${list.size}|${c.connectTime}|$silent"
        if (key == lastKey) return
        lastKey = key
        channels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val open = PendingIntent.getActivity(context, 1, CallActivity.intent(context), flags())
        val title = c.title.ifBlank { tr("Numer prywatny") }
        // Gdy w tytule jest nazwa, numer trafia do treści; gdy jest tam numer – nie powtarzamy go.
        val extraNumber = c.number.takeIf { it.isNotBlank() && PhoneText.digits(it) != PhoneText.digits(title) }?.let { PhoneText.pretty(it) }
        fun withNumber(text: String) = listOfNotNull(text, extraNumber).joinToString(" · ")
        val person = Person.Builder().setName(title).setImportant(true).apply {
            if (c.number.isNotBlank()) setUri("tel:${c.number}")
            c.photoUri?.let { runCatching { setIcon(Icon.createWithContentUri(Uri.parse(it))) } }
        }.build()

        val n = if (c.ringing) {
            val answer = PendingIntent.getActivity(context, 2, CallActivity.intent(context, answer = true), flags())
            val decline = action(context, CallActionReceiver.ACTION_DECLINE, 3)
            val b = Notification.Builder(context, CH_INCOMING)
                .setSmallIcon(R.drawable.ic_stat_call)
                .setContentTitle(title)
                .setContentText(withNumber(if (list.size > 1) tr("Połączenie oczekujące") else tr("Połączenie przychodzące")))
                .setCategory(Notification.CATEGORY_CALL)
                .setOngoing(true)
                .setContentIntent(open)
                .setFullScreenIntent(open, true)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
            if (Build.VERSION.SDK_INT >= 31) {
                b.setStyle(Notification.CallStyle.forIncomingCall(person, decline, answer))
            } else {
                b.addAction(Notification.Action.Builder(null, tr("Odrzuć"), decline).build())
                b.addAction(Notification.Action.Builder(null, tr("Odbierz"), answer).build())
            }
            b.build()
        } else {
            val hangup = action(context, CallActionReceiver.ACTION_HANGUP, 4)
            val text = when {
                c.selectingAccount -> tr("Wybierz kartę SIM")
                c.dialing -> tr("Łączenie…")
                c.held -> tr("Zawieszone")
                list.size > 1 -> tr("{0} połączenia", list.size)
                else -> tr("Trwa rozmowa")
            }
            val b = Notification.Builder(context, CH_ONGOING)
                .setSmallIcon(R.drawable.ic_stat_call)
                .setContentTitle(title)
                .setContentText(withNumber(text))
                .setCategory(Notification.CATEGORY_CALL)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
            if (c.active && c.connectTime > 0) {
                b.setUsesChronometer(true).setWhen(c.connectTime).setShowWhen(true)
            }
            if (Build.VERSION.SDK_INT >= 31 && !plainOngoing) {
                b.setStyle(Notification.CallStyle.forOngoingCall(person, hangup))
            } else {
                b.addAction(Notification.Action.Builder(null, tr("Rozłącz"), hangup).build())
            }
            if (c.number.isNotBlank()) b.addAction(copyAction(context, ID_CALL, nameAndNumber(c.title, c.number), listOf(c.number)))
            b.build()
        }
        if (!post(nm, n) && !c.ringing && !plainOngoing) {
            // Styl połączenia odrzucony – ten sam stan jeszcze raz jako zwykłe powiadomienie.
            plainOngoing = true
            lastKey = ""
            update(context, silent)
        }
    }

    /** Ustawiane, gdy system nie przyjął stylu połączenia dla trwającej rozmowy. */
    private var plainOngoing = false

    /**
     * Styl połączenia wymaga usługi pierwszoplanowej (rozmowa trwa) albo intencji pełnoekranowej
     * (dzwoni). InCallService jest awansowana do pierwszego planu; gdy to się nie uda – zwykłe powiadomienie.
     */
    private fun post(nm: NotificationManager, n: Notification): Boolean {
        val svc = CallManager.service
        if (svc != null && Build.VERSION.SDK_INT >= 30) {
            val fg = runCatching {
                svc.startForeground(ID_CALL, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_PHONE_CALL)
            }.isSuccess
            if (fg) return true
        }
        return runCatching { nm.notify(ID_CALL, n) }.isSuccess
    }

    fun cancel(context: Context) {
        lastKey = ""
        runCatching { CallManager.service?.stopForeground(android.app.Service.STOP_FOREGROUND_REMOVE) }
        context.getSystemService(NotificationManager::class.java)?.cancel(ID_CALL)
    }

    /** Jedno nieodebrane połączenie na liście w powiadomieniu. */
    class Missed(val number: String, val name: String?, val time: String)

    /**
     * Nieodebrane: jedno zbiorcze powiadomienie z akcjami „Oddzwoń”, „Wiadomość” i „Kopiuj”.
     * [recent] – ostatnie nieodebrane z rejestru, pokazywane po rozwinięciu.
     */
    fun missed(context: Context, count: Int, number: String?, name: String?, recent: List<Missed> = emptyList()) {
        channels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val open = PendingIntent.getActivity(
            context, 10,
            Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_SHOW_RECENTS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            flags(),
        )
        val clear = action(context, CallActionReceiver.ACTION_MISSED_SEEN, 11)
        val who = nameAndNumber(name, number)
        val full = if (count > 1 && recent.size > 1) {
            recent.joinToString("\n") { "${it.time}  ${nameAndNumber(it.name, it.number).replace("\n", " · ")}" }
        } else {
            who
        }
        val numbers = (listOfNotNull(number) + if (count > 1) recent.map { it.number } else emptyList())
            .filter { it.isNotBlank() }.distinctBy { PhoneText.key(it) }
        val b = Notification.Builder(context, CH_MISSED)
            .setSmallIcon(R.drawable.ic_stat_missed)
            .setContentTitle(if (count > 1) tr("Nieodebrane połączenia: {0}", count) else tr("Nieodebrane połączenie"))
            .setContentText(who.replace("\n", " · ").let { if (count > 1) tr("Ostatnie: {0}", it) else it })
            .setStyle(Notification.BigTextStyle().bigText(full))
            .setCategory(Notification.CATEGORY_MISSED_CALL)
            .setContentIntent(open)
            .setDeleteIntent(clear)
            .setAutoCancel(true)
            .setShowWhen(true)
        if (!number.isNullOrBlank()) {
            val callBack = PendingIntent.getBroadcast(
                context, 12,
                Intent(context, CallActionReceiver::class.java).setAction(CallActionReceiver.ACTION_CALL_BACK).putExtra(CallActionReceiver.EXTRA_NUMBER, number),
                flags(),
            )
            val sms = PendingIntent.getActivity(
                context, 13,
                Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                flags(),
            )
            b.addAction(Notification.Action.Builder(null, tr("Oddzwoń"), callBack).build())
            b.addAction(Notification.Action.Builder(null, tr("Wiadomość"), sms).build())
        }
        if (numbers.isNotEmpty()) b.addAction(copyAction(context, ID_MISSED, full, numbers))
        runCatching { nm.notify(ID_MISSED, b.build()) }
    }

    fun cancelMissed(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(ID_MISSED)
    }

    fun blocked(context: Context, number: String, reason: String) {
        channels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val open = PendingIntent.getActivity(
            context, 20,
            Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_SHOW_BLOCKED).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            flags(),
        )
        val who = nameAndNumber(null, number)
        val b = Notification.Builder(context, CH_BLOCKED)
            .setSmallIcon(R.drawable.ic_stat_block)
            .setContentTitle(tr("Zablokowano połączenie"))
            .setContentText("$who · $reason")
            .setStyle(Notification.BigTextStyle().bigText("$who\n$reason"))
            .setContentIntent(open)
            .setAutoCancel(true)
        if (number.isNotBlank()) b.addAction(copyAction(context, ID_BLOCKED, "$who\n$reason", listOf(number)))
        runCatching { nm.notify(ID_BLOCKED, b.build()) }
    }

    /** Identyfikator stały dla wpisu: wynik zastępuje powiadomienie „asystent odbiera”. */
    fun aiNotificationId(id: String): Int = 2000 + (id.hashCode() and 0xFFF)

    private fun aiOpen(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 30,
        Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_SHOW_AI).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        flags(),
    )

    private fun aiWho(r: AiRecord): String =
        r.caller ?: r.number.takeIf { it.isNotBlank() }?.let { PhoneText.pretty(it) } ?: tr("Numer prywatny")

    /** Ciche powiadomienie na czas rozmowy agenta. */
    fun aiLive(context: Context, r: AiRecord) {
        channels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val n = Notification.Builder(context, CH_BLOCKED)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(tr("Asystent AI odbiera połączenie"))
            .setContentText(aiWho(r))
            .setContentIntent(aiOpen(context))
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(aiNotificationId(r.id), n) }
    }

    /** Wynik rozmowy: jedno zdanie streszczenia, „Oddzwoń” i „Zablokuj”. */
    fun aiResult(context: Context, r: AiRecord, cfg: AiScreening) {
        channels(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val id = aiNotificationId(r.id)
        if (r.status == AiStatus.DONE && r.verdict == AiVerdict.SPAM && !cfg.notifySpam) {
            nm.cancel(id)
            return
        }
        val who = aiWho(r)
        val title = when {
            r.status == AiStatus.MISSED -> tr("Asystent nie odebrał: {0}", who)
            r.transferred -> tr("Asystent przełączył: {0}", who)
            r.verdict == AiVerdict.IMPORTANT -> tr("Ważne: {0}", who)
            r.verdict == AiVerdict.SPAM -> tr("Spam zatrzymany: {0}", who)
            r.verdict == AiVerdict.MESSAGE -> tr("Wiadomość: {0}", who)
            else -> tr("Asystent rozmawiał: {0}", who)
        }
        val text = when {
            r.status == AiStatus.MISSED -> tr("Połączenie nie dotarło do agenta. Sprawdź przekierowanie u operatora i oddzwoń.")
            else -> r.summary ?: tr("Brak streszczenia – szczegóły w historii asystenta")
        }
        val full = nameAndNumber(r.caller, r.number) + "\n" + text
        val quiet = r.verdict == AiVerdict.SPAM || r.transferred
        val b = Notification.Builder(context, if (quiet) CH_BLOCKED else CH_AI)
            .setSmallIcon(if (r.status == AiStatus.MISSED) R.drawable.ic_stat_missed else R.drawable.ic_stat_call)
            .setContentTitle(title)
            .setContentText(text)
            // Tytuł mieści jeden wiersz – pełna nazwa i numer są też w rozwiniętej treści.
            .setStyle(Notification.BigTextStyle().bigText(full))
            .setContentIntent(aiOpen(context))
            .setAutoCancel(true)
            .setShowWhen(true)
        if (r.number.isNotBlank()) {
            val callBack = PendingIntent.getBroadcast(
                context, id,
                Intent(context, CallActionReceiver::class.java).setAction(CallActionReceiver.ACTION_CALL_BACK)
                    .putExtra(CallActionReceiver.EXTRA_NUMBER, r.number),
                flags(),
            )
            val block = PendingIntent.getBroadcast(
                context, id + 5000,
                Intent(context, CallActionReceiver::class.java).setAction(CallActionReceiver.ACTION_AI_BLOCK)
                    .putExtra(CallActionReceiver.EXTRA_NUMBER, r.number)
                    .putExtra(CallActionReceiver.EXTRA_NOTIFICATION, id),
                flags(),
            )
            b.addAction(Notification.Action.Builder(null, tr("Oddzwoń"), callBack).build())
            b.addAction(Notification.Action.Builder(null, tr("Zablokuj"), block).build())
        }
        b.addAction(copyAction(context, id, full, listOf(r.number).filter { it.isNotBlank() }))
        runCatching { nm.notify(id, b.build()) }
    }
}
