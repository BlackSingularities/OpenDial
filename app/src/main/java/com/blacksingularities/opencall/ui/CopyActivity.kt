package com.blacksingularities.opencall.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.sp
import com.blacksingularities.opencall.data.PhoneText
import com.blacksingularities.opencall.data.SettingsStore
import com.blacksingularities.opencall.i18n.I18n
import com.blacksingularities.opencall.i18n.tr
import com.blacksingularities.opencall.ui.components.ActionRow
import com.blacksingularities.opencall.ui.components.DarkDialog
import com.blacksingularities.opencall.ui.components.PillButton
import com.blacksingularities.opencall.ui.theme.LocalHaptics
import com.blacksingularities.opencall.ui.theme.OpenDialTheme
import com.blacksingularities.opencall.ui.theme.Palette
import com.blacksingularities.opencall.ui.theme.isDark

/**
 * Okno „Kopiuj” z powiadomienia. Od razu kopiuje numer (a bez numeru całą treść) i pokazuje pełny
 * tekst do zaznaczenia – w samym powiadomieniu system na to nie pozwala.
 */
class CopyActivity : ComponentActivity() {
    private var body by mutableStateOf("")
    private var numbers by mutableStateOf(emptyList<String>())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settings = SettingsStore(this).load()
        I18n.apply(settings.language)
        read(intent, copyNow = savedInstanceState == null)
        setContent {
            OpenDialTheme(dark = isDark(settings.theme)) {
                CompositionLocalProvider(LocalHaptics provides settings.haptics) {
                    DarkDialog(
                        tr("Treść powiadomienia"),
                        onDismiss = ::finish,
                        buttons = { PillButton(tr("Zamknij"), primary = false, onClick = ::finish) },
                    ) {
                        SelectionContainer {
                            Text(body, fontSize = 18.sp, lineHeight = 26.sp, color = Palette.Fg)
                        }
                        Text(tr("Przytrzymaj tekst, aby zaznaczyć i skopiować fragment."), fontSize = 12.sp, color = Palette.TextDim)
                        numbers.forEach { n ->
                            ActionRow(Icons.Rounded.ContentCopy, if (numbers.size == 1) tr("Kopiuj numer") else PhoneText.pretty(n)) { copy(n) }
                        }
                        ActionRow(Icons.Rounded.ContentCopy, tr("Kopiuj wszystko")) { copy(body) }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        read(intent, copyNow = true)
    }

    private fun read(intent: Intent, copyNow: Boolean) {
        body = intent.getStringExtra(EXTRA_TEXT).orEmpty()
        numbers = intent.getStringArrayListExtra(EXTRA_NUMBERS).orEmpty()
        if (copyNow) copy(numbers.firstOrNull() ?: body)
    }

    private fun copy(text: String) {
        if (text.isBlank()) return
        getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("number", text))
        // Od Androida 13 potwierdzenie pokazuje system.
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(this, tr("Skopiowano"), Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val EXTRA_TEXT = "text"
        private const val EXTRA_NUMBERS = "numbers"

        /** [id] powiadomienia trafia do adresu, żeby każde miało własną treść do skopiowania. */
        fun intent(context: Context, id: Int, text: String, numbers: List<String>): Intent =
            Intent(context, CopyActivity::class.java)
                .setData(Uri.fromParts("opendial-copy", id.toString(), null))
                .putExtra(EXTRA_TEXT, text)
                .putStringArrayListExtra(EXTRA_NUMBERS, ArrayList(numbers))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
