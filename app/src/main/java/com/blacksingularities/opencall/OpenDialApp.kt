package com.blacksingularities.opencall

import com.blacksingularities.opencall.data.AutoBackup
import com.blacksingularities.opencall.reminders.CallbackReminders
import com.blacksingularities.opencall.launcher.LauncherSyncJob
import com.blacksingularities.opencall.feedback.Feedback
import android.app.Application
import com.blacksingularities.opencall.call.CallManager
import com.blacksingularities.opencall.call.CallNotifications
import com.blacksingularities.opencall.data.PhoneText
import com.blacksingularities.opencall.data.SettingsStore
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import java.util.Locale
import com.blacksingularities.opencall.i18n.I18n

class OpenDialApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Najpierw raporty awarii: błąd w tle, bez otwartego okna, też ma zostać zapisany.
        Feedback.install(this, "opencall")
        val store = SettingsStore(this)
        runCatching { store.forgetOtherPhone(this) }
        val settings = store.load()
        I18n.apply(settings.language)
        CallManager.attach(this)
        CallNotifications.channels(this)
        LauncherSyncJob.schedule(this)
        runCatching { CallbackReminders.schedule(this) }
        runCatching { AutoBackup.schedule(this, settings) }
        // Podział numerów na bloki według kraju karty SIM / sieci (baza numeracji Androida).
        val app = this
        PhoneText.countryFormatter = { n -> PhoneNumberUtils.formatNumber(n, countryIso(app)) }
    }

    private fun countryIso(context: android.content.Context): String {
        val tm = context.getSystemService(TelephonyManager::class.java)
        val iso = runCatching { tm?.simCountryIso?.takeIf { it.isNotBlank() } ?: tm?.networkCountryIso?.takeIf { it.isNotBlank() } }.getOrNull()
            ?: Locale.getDefault().country.takeIf { it.isNotBlank() }
            ?: "PL"
        return iso.uppercase(Locale.ROOT)
    }
}
