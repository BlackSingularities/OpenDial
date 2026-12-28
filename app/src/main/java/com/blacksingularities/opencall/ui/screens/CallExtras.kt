package com.blacksingularities.opencall.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.blacksingularities.opencall.data.Contact
import com.blacksingularities.opencall.data.PhoneText
import com.blacksingularities.opencall.i18n.tr
import com.blacksingularities.opencall.reminders.CallbackReminders
import com.blacksingularities.opencall.ui.AppViewModel
import com.blacksingularities.opencall.ui.Format
import com.blacksingularities.opencall.ui.VoicemailPlayer
import com.blacksingularities.opencall.ui.components.ActionRow
import com.blacksingularities.opencall.ui.components.ChoiceDialog
import com.blacksingularities.opencall.ui.components.DarkDialog
import com.blacksingularities.opencall.ui.components.DarkField
import com.blacksingularities.opencall.ui.components.PillButton
import com.blacksingularities.opencall.ui.components.RoundIcon
import com.blacksingularities.opencall.ui.theme.Palette
import kotlinx.coroutines.delay

/**
 * Wybór kontaktu z wyszukiwaniem po nazwie i numerze. [perNumber] – każdy numer osobno (szybkie
 * wybieranie); [onNew] – dodatkowa pozycja „Utwórz nowy kontakt”.
 */
@Composable
fun ContactPicker(
    contacts: List<Contact>,
    title: String,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    perNumber: Boolean = false,
    onNew: (() -> Unit)? = null,
    onPick: (Contact, String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val rows = remember(contacts, query, perNumber) {
        val q = PhoneText.fold(query.trim())
        contacts.filter { c -> q.isEmpty() || c.searchName.contains(q) || c.numbers.any { PhoneText.numberMatches(it.number, q) } }
            .flatMap { c -> if (perNumber) c.numbers.map { c to it.number } else listOf(c to c.primaryNumber?.number.orEmpty()) }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .padding(20.dp)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Palette.PanelHigh)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Palette.Fg, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            if (subtitle != null) Text(subtitle, color = Palette.TextDim, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            DarkField(query, { query = it }, tr("Szukaj"), leading = Icons.Rounded.Search)
            if (onNew != null) ActionRow(Icons.Rounded.PersonAdd, tr("Utwórz nowy kontakt"), onClick = onNew)
            if (rows.isEmpty()) Text(tr("Nic nie znaleziono"), color = Palette.TextDim, fontSize = 13.sp)
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(rows) { (c, number) ->
                    ActionRow(Icons.Rounded.Person, c.name, number.takeIf { it.isNotEmpty() }?.let { PhoneText.pretty(it) }) { onPick(c, number) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { PillButton(tr("Anuluj"), primary = false, onClick = onDismiss) }
        }
    }
}

/** Treść notatki do rozmowy; [onDelete] tylko przy istniejącej. */
@Composable
fun NoteDialog(who: String, initial: String, onDismiss: () -> Unit, onDelete: (() -> Unit)? = null, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    DarkDialog(
        tr("Notatka do rozmowy"),
        onDismiss = onDismiss,
        buttons = {
            if (onDelete != null) PillButton(tr("Usuń"), danger = true, onClick = onDelete)
            PillButton(tr("Anuluj"), primary = false, onClick = onDismiss)
            PillButton(tr("Zapisz"), enabled = text.isNotBlank()) { onSave(text.trim()) }
        },
    ) {
        Text(who, color = Palette.TextDim, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        DarkField(text, { text = it.take(2000) }, tr("Notatka"), singleLine = false, minLines = 3, capitalization = KeyboardCapitalization.Sentences)
    }
}

/** Okna otwierane z kilku ekranów: notatka, „oddzwoń później” i dopisanie numeru z innej aplikacji. */
@Composable
fun SharedDialogs(vm: AppViewModel) {
    vm.noteEdit?.let { (number, note) ->
        NoteDialog(
            vm.contactFor(number)?.name ?: PhoneText.pretty(number),
            note?.text.orEmpty(),
            onDismiss = { vm.noteEdit = null },
            onDelete = note?.let { n -> { vm.deleteNote(n.id) } },
        ) { vm.saveNote(number, note, it) }
    }
    vm.callbackFor?.let { number ->
        val choices = remember(number) { CallbackReminders.choices() }
        ChoiceDialog(
            tr("Oddzwoń później"),
            choices.map { Icons.Rounded.Alarm to it.first },
            onDismiss = { vm.callbackFor = null },
            subtitle = vm.contactFor(number)?.name ?: PhoneText.pretty(number),
        ) { vm.setCallback(number, choices[it].second) }
    }
    vm.insertNumber?.let { (number, name) ->
        ContactPicker(
            vm.contacts,
            tr("Dodaj do kontaktu"),
            onDismiss = { vm.insertNumber = null },
            subtitle = tr("Numer {0}", PhoneText.pretty(number)),
            onNew = {
                vm.insertNumber = null
                vm.newContact(number, name)
            },
        ) { c, _ ->
            vm.insertNumber = null
            vm.addNumberTo(c.id, number)
        }
    }
}

/** Wiersz menu: ustawia przypomnienie albo – gdy już jest – pokazuje jego porę i je usuwa. */
@Composable
fun CallbackRow(vm: AppViewModel, number: String, onDone: () -> Unit = {}) {
    val set = vm.callbacks.firstOrNull { PhoneText.sameNumber(it.number, number) }
    if (set != null) {
        ActionRow(Icons.Rounded.Alarm, tr("Usuń przypomnienie o oddzwonieniu"), Format.full(set.at)) {
            onDone()
            vm.cancelCallback(number)
        }
    } else {
        ActionRow(Icons.Rounded.Alarm, tr("Oddzwoń później"), tr("Powiadomienie o wybranej porze")) {
            onDone()
            vm.callbackFor = number
        }
    }
}

/** Odtwarzacz poczty głosowej: przewijanie, czas i przełączanie głośnik / słuchawka telefonu. */
@Composable
fun VoicemailControls() {
    LaunchedEffect(VoicemailPlayer.playingId) {
        while (VoicemailPlayer.playingId != null) {
            VoicemailPlayer.tick()
            delay(250)
        }
    }
    val total = VoicemailPlayer.durationMs.coerceAtLeast(1)
    val seek = tr("Pozycja nagrania")
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(PhoneText.duration(VoicemailPlayer.positionMs / 1000L), fontSize = 12.sp, color = Palette.TextDim)
        Slider(
            value = VoicemailPlayer.positionMs.coerceIn(0, total).toFloat(),
            onValueChange = { VoicemailPlayer.seek(it.toInt()) },
            valueRange = 0f..total.toFloat(),
            colors = SliderDefaults.colors(thumbColor = Palette.Fg, activeTrackColor = Palette.Fg, inactiveTrackColor = Palette.Fg.copy(alpha = 0.15f)),
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { contentDescription = seek },
        )
        Text(PhoneText.duration(VoicemailPlayer.durationMs / 1000L), fontSize = 12.sp, color = Palette.TextDim)
        RoundIcon(
            if (VoicemailPlayer.speaker) Icons.AutoMirrored.Rounded.VolumeUp else Icons.Rounded.Hearing,
            if (VoicemailPlayer.speaker) tr("Przełącz na słuchawkę telefonu") else tr("Przełącz na głośnik"),
            modifier = Modifier.padding(start = 8.dp),
            size = 40.dp,
        ) { VoicemailPlayer.toggleSpeaker() }
    }
}
