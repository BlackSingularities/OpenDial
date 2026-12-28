package com.blacksingularities.opencall.ui

import androidx.compose.material.icons.rounded.EditNote
import com.blacksingularities.opencall.ui.components.SwitchRow
import android.telecom.CallAudioState
import android.telecom.DisconnectCause
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.stateDescription
import com.blacksingularities.opencall.i18n.I18n
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AddIcCall
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.rounded.Dialpad
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Headset
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.PhonePaused
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.SwapCalls
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blacksingularities.opencall.call.CallManager
import com.blacksingularities.opencall.call.CallView
import com.blacksingularities.opencall.data.AppSettings
import com.blacksingularities.opencall.data.PhoneText
import com.blacksingularities.opencall.i18n.tr
import com.blacksingularities.opencall.ui.components.ActionRow
import com.blacksingularities.opencall.ui.components.ChoiceDialog
import com.blacksingularities.opencall.ui.components.DarkDialog
import com.blacksingularities.opencall.ui.components.DarkField
import com.blacksingularities.opencall.ui.components.PillButton
import com.blacksingularities.opencall.ui.theme.GlassIconButton
import com.blacksingularities.opencall.ui.theme.MonoDigits
import com.blacksingularities.opencall.ui.theme.Palette
import com.blacksingularities.opencall.ui.theme.reactive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun InCallScreen(
    calls: List<CallView>,
    audio: CallAudioState?,
    ended: CallView?,
    settings: AppSettings,
    dialpadRequested: Boolean,
    onDialpadShown: () -> Unit,
    onAddCall: () -> Unit,
    onMinimize: () -> Unit,
) {
    val primary = CallManager.primary(calls)
    // W trakcie rozłączania nie ma już głównego połączenia – zostaje na ekranie z zatrzymanym czasem.
    val shown = primary ?: ended ?: calls.firstOrNull()
    var dialpad by remember { mutableStateOf(false) }
    var replies by remember { mutableStateOf(false) }
    var routes by remember { mutableStateOf(false) }
    var members by remember { mutableStateOf(false) }
    var rttPanel by remember { mutableStateOf(false) }
    var noteFor by remember { mutableStateOf<Pair<String, String>?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(dialpadRequested) {
        if (dialpadRequested) {
            dialpad = true
            onDialpadShown()
        }
    }

    val glow by animateColorAsState(
        when {
            primary == null -> Palette.Record
            primary.ringing -> Palette.Answer
            primary.held -> Palette.Hold
            else -> Palette.Talk
        },
        tween(600),
        label = "glow",
    )
    val breathe = rememberInfiniteTransition(label = "bg")
    val glowAlpha by breathe.animateFloat(0.22f, 0.36f, infiniteRepeatable(tween(2600), RepeatMode.Reverse), label = "glowAlpha")
    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.Call.Ink)
            .drawBehind {
                // Miękka poświata za awatarem: zielona – dzwoni, niebieska – rozmowa, czerwona – koniec.
                drawRect(
                    Brush.radialGradient(
                        listOf(glow.copy(alpha = glowAlpha), Color.Transparent),
                        center = Offset(size.width / 2, size.height * 0.32f),
                        radius = size.maxDimension * 0.62f,
                    ),
                )
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)), startY = size.height * 0.55f))
            }
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        if (shown == null) return@Box
        val ringing = primary?.ringing == true
        val others = calls.filter { it.call != primary?.call }
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!ringing && primary != null) {
                    GlassIconButton(Icons.Rounded.ExpandMore, tr("Zwiń do aplikacji"), size = 40.dp, onClick = onMinimize)
                } else {
                    Spacer(Modifier.size(40.dp))
                }
                Spacer(Modifier.weight(1f))
                if (shown.emergency) {
                    Text(tr("Połączenie alarmowe"), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(50)).background(Palette.Record).padding(horizontal = 10.dp, vertical = 4.dp))
                    Spacer(Modifier.width(6.dp))
                }
                // Jakość i droga połączenia: Wi-Fi Calling, dźwięk HD (VoLTE / VoWiFi).
                listOfNotNull(
                    tr("Wi-Fi").takeIf { shown.wifi },
                    tr("HD").takeIf { shown.hd },
                ).forEach { tag ->
                    Text(
                        tag,
                        color = Palette.Call.TextDim,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color.White.copy(alpha = 0.08f))
                            .semantics { contentDescription = if (tag == tr("HD")) tr("Dźwięk HD") else tr("Połączenie przez Wi-Fi") }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                }
                shown.accountLabel?.let {
                    Text(it, color = Palette.Call.TextDim, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.08f)).padding(horizontal = 10.dp, vertical = 4.dp))
                }
                Spacer(Modifier.weight(1f))
                if (!ringing && primary != null && primary.number.isNotBlank()) {
                    GlassIconButton(Icons.Rounded.EditNote, tr("Dodaj notatkę"), size = 40.dp) { noteFor = primary.number to primary.title.ifBlank { PhoneText.pretty(primary.number) } }
                } else {
                    Spacer(Modifier.size(40.dp))
                }
            }
            // Pasek drugiego połączenia: zawieszone / oczekujące – dotknięcie zamienia.
            others.forEach { o ->
                Row(
                    Modifier
                        .padding(top = 10.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color.White.copy(alpha = 0.07f))
                        .reactive(tr("Przełącz na to połączenie"), enabled = !ringing && o.held) { CallManager.swap() }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(o.title, o.photoUri, 32.dp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(o.title.ifBlank { tr("Numer prywatny") }, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (o.held) tr("Zawieszone · dotknij, aby wrócić") else stateText(o), fontSize = 11.sp, color = Palette.Call.TextDim)
                    }
                    Icon(if (o.held) Icons.Rounded.PhonePaused else Icons.Rounded.PhoneInTalk, null, tint = Palette.Call.TextDim)
                }
            }

            // Nagłówek dostaje tylko miejsce, które zostaje po przyciskach. Column mierzy elementy
            // bez wagi jako pierwsze, więc panel z przyciskiem „Rozłącz” zawsze mieści się w całości,
            // a na niskich ekranach (albo przy powiększonej czcionce) zmniejsza się awatar.
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = BiasAlignment(0f, -0.25f),
            ) {
                CallerHeader(shown, primary == null, settings, room = maxHeight)
            }

            AnimatedContent(
                targetState = when {
                    primary == null -> 0
                    ringing -> 1
                    else -> 2
                },
                transitionSpec = { (fadeIn(tween(200)) + slideInVertically { it / 4 }) togetherWith fadeOut(tween(150)) },
                label = "callMode",
            ) { mode ->
                when (mode) {
                    1 -> if (primary != null) IncomingControls(primary, others, settings, onReplies = { replies = true })
                    2 -> if (primary != null) OngoingControls(
                        primary, calls, audio,
                        onDialpad = { dialpad = true },
                        onRoutes = { routes = true },
                        onAddCall = onAddCall,
                        onMembers = { members = true },
                        onRtt = {
                            if (!primary.rtt) CallManager.requestRtt(primary.call)
                            rttPanel = true
                        },
                    )
                    else -> Spacer(Modifier.height(140.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
        }

        AnimatedVisibility(
            visible = dialpad && primary != null && !ringing,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            if (primary != null) InCallDialpad(primary, settings) { dialpad = false }
        }
    }

    if (replies && primary != null) {
        ReplySheet(primary, settings, onDismiss = { replies = false }) { text ->
            replies = false
            CallManager.reject(primary.call, text)
        }
    }
    if (rttPanel && primary != null && !primary.ended) {
        RttPanel(primary) { rttPanel = false }
    }
    if (primary?.selectingAccount == true) AccountPicker(primary)
    RttRequestDialog(onAccepted = { rttPanel = true })
    PostDialDialog()
    noteFor?.let { (number, who) ->
        com.blacksingularities.opencall.ui.screens.NoteDialog(who, "", onDismiss = { noteFor = null }) { text ->
            noteFor = null
            com.blacksingularities.opencall.data.CallNotes(context).add(number, text)
        }
    }
    if (routes && audio != null) {
        AudioRouteDialog(audio) { routes = false }
    }
    if (members && primary != null && primary.conference) {
        val list = remember(primary, calls) { CallManager.conferenceMembers(primary.call) }
        DarkDialog(tr("Uczestnicy konferencji"), onDismiss = { members = false }, buttons = { PillButton(tr("Zamknij"), primary = false) { members = false } }) {
            list.forEach { m ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(m.title, m.photoUri, 36.dp)
                    Spacer(Modifier.width(10.dp))
                    Text(m.title.ifBlank { tr("Numer prywatny") }, Modifier.weight(1f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    GlassIconButton(Icons.AutoMirrored.Rounded.CallSplit, tr("Rozmawiaj osobno"), size = 36.dp) { m.call.splitFromConference() }
                    Spacer(Modifier.width(6.dp))
                    GlassIconButton(Icons.Rounded.CallEnd, tr("Rozłącz uczestnika"), size = 36.dp, background = Palette.Record) { m.call.disconnect() }
                }
            }
        }
    }
}

/** Telecom pyta o kartę SIM (np. „Oddzwoń” bez karty domyślnej). Anulowanie kończy połączenie. */
@Composable
private fun AccountPicker(c: CallView) {
    val choices = remember(c.call) { CallManager.accountChoices(c.call) }
    var keep by remember(c.call) { mutableStateOf(false) }
    ChoiceDialog(
        tr("Zadzwoń z karty"),
        choices.map { Icons.Rounded.SimCard to listOfNotNull(it.label, it.number).joinToString(" · ") },
        onDismiss = { c.call.disconnect() },
        subtitle = if (choices.isEmpty()) tr("Brak dostępnej karty SIM") else c.title.ifBlank { null },
        footer = if (choices.size < 2) null else {
            { SwitchRow(Icons.Rounded.SimCard, tr("Zapamiętaj wybór"), tr("Ta karta będzie domyślna w OpenDial"), keep) { keep = it } }
        },
    ) { i -> CallManager.selectAccount(c.call, choices[i], remember = keep) }
}

/**
 * Odrzucenie z wiadomością: dolny panel jak klawiatura w trakcie rozmowy. Gotowe odpowiedzi
 * jako dymki wiadomości – dotknięcie od razu odrzuca i wysyła; na dole pole na własny tekst.
 */
@Composable
private fun ReplySheet(c: CallView, settings: AppSettings, onDismiss: () -> Unit, onSend: (String) -> Unit) {
    var own by remember(c.call) { mutableStateOf("") }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(Palette.Call.Panel)
                    // Dotknięcie panelu nie zamyka go (pochłania je zamiast tła).
                    .pointerInput(Unit) { detectTapGestures { } }
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .imePadding()
                    .padding(horizontal = 16.dp)
                    .padding(top = 10.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.25f)))
                Spacer(Modifier.height(16.dp))
                Text(tr("Odrzuć z wiadomością"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                val to = c.name ?: PhoneText.pretty(c.number)
                if (to.isNotBlank()) Text(tr("Do: {0}", to), color = Palette.Call.TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.height(16.dp))
                Column(
                    Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    settings.quickReplies.forEach { r ->
                        val text = tr(r)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .reactive(tr("Odrzuć i wyślij: {0}", text), pressScale = 0.97f) { onSend(text) }
                                .clip(RoundedCornerShape(20.dp))
                                .background(Color.White.copy(alpha = 0.07f))
                                .padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(text, color = Color.White, fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(10.dp))
                            Box(Modifier.size(34.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
                                Icon(Icons.AutoMirrored.Rounded.Send, null, tint = Color.White, modifier = Modifier.size(17.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                // Własna wiadomość: pole w kształcie pigułki z przyciskiem wysyłania.
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.07f))
                        .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (own.isEmpty()) Text(tr("Własna wiadomość…"), color = Palette.Call.TextFaint, fontSize = 15.sp)
                        androidx.compose.foundation.text.BasicTextField(
                            value = own,
                            onValueChange = { own = it },
                            textStyle = androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 15.sp),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(Color.White),
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth().semantics { contentDescription = tr("Własna wiadomość…") },
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    val ready = own.isNotBlank()
                    Box(
                        Modifier
                            .reactive(tr("Odrzuć i wyślij"), enabled = ready) { onSend(own.trim()) }
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(if (ready) Color.White else Color.White.copy(alpha = 0.1f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, null, tint = if (ready) Palette.Call.Ink else Color.White, modifier = Modifier.size(19.dp))
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    tr("Wiadomość wyśle domyślna aplikacja SMS. Treści zmienisz w ustawieniach."),
                    color = Palette.Call.TextFaint,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                PillButton(tr("Anuluj"), primary = false, onClick = onDismiss)
            }
        }
    }
}

private fun stateText(c: CallView): String = when {
    c.ringing -> if (c.video) tr("Połączenie wideo") else tr("Połączenie przychodzące")
    c.selectingAccount -> tr("Wybierz kartę SIM")
    c.dialing -> tr("Łączenie…")
    c.held -> tr("Zawieszone")
    c.ended -> tr("Połączenie zakończone")
    else -> ""
}

/** Imię, numer, typ numeru, stan i licznik czasu rozmowy. */
@Composable
private fun CallerHeader(c: CallView, ended: Boolean, settings: AppSettings, room: Dp = Dp.Infinity) {
    val pulse = rememberInfiniteTransition(label = "ring")
    val scale by pulse.animateFloat(1f, 1.05f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "ringScale")
    val wave by pulse.animateFloat(0f, 1f, infiniteRepeatable(tween(1800)), label = "wave")
    val waves = (c.ringing || c.dialing) && !ended
    val waveColor = if (c.ringing) Palette.Answer else Color.White
    // Mało miejsca (niski ekran, duża czcionka): mniejszy awatar i węższe kręgi, a przy bardzo
    // ciasnym układzie sam tekst – przyciski pod spodem nigdy nie są ściskane.
    val compact = room < 340.dp
    val showAvatar = room >= 220.dp
    // W trakcie rozmowy awatar ustępuje miejsca przełącznikom; przy dzwonieniu jest największy.
    val targetAvatar = when {
        compact -> 72.dp
        c.ringing || c.dialing -> 132.dp
        else -> 112.dp
    }
    val avatarSize by animateDpAsState(targetAvatar, tween(400), label = "avatar")
    val ring = if (compact) 28.dp else 76.dp
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (showAvatar) Box(
            Modifier
                .size(avatarSize + ring)
                .drawBehind {
                    val base = avatarSize.toPx() / 2
                    // Delikatna obwódka dookoła awatara – zdjęcie i inicjały nie zlewają się z tłem.
                    drawCircle(Color.White.copy(alpha = 0.10f), radius = base + 5.dp.toPx(), style = Stroke(1.dp.toPx()))
                    if (!waves) return@drawBehind
                    // Trzy rozchodzące się kręgi – „dzwoni” widać bez czytania.
                    for (i in 0 until 3) {
                        val t = (wave + i / 3f) % 1f
                        drawCircle(waveColor.copy(alpha = (1f - t) * 0.32f), radius = base + 6.dp.toPx() + t * (size.minDimension / 2 - base), style = Stroke(1.5.dp.toPx()))
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Avatar(c.title, c.photoUri, avatarSize, modifier = if (c.ringing) Modifier.scale(scale) else Modifier)
        }
        Spacer(Modifier.height(4.dp))
        StatusLabel(c, ended)
        Spacer(Modifier.height(8.dp))
        // Bez nazwy kontaktu: numer w blokach według kraju („71 731 95 00”).
        val title = c.name ?: PhoneText.pretty(c.number)
        Text(
            title.ifBlank { tr("Numer prywatny") },
            fontSize = if (title.length > 18) 28.sp else 34.sp,
            lineHeight = if (title.length > 18) 32.sp else 38.sp,
            // Kolor jawnie: ekran rozmowy jest zawsze ciemny, niezależnie od motywu aplikacji.
            color = Color.White,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        val sub = buildList {
            c.label?.let { add(it) }
            if (c.name != null && c.number.isNotBlank()) add(PhoneText.pretty(c.number))
            if (c.conference) add(tr("Konferencja · {0}", c.children))
        }.joinToString(" · ")
        if (sub.isNotBlank()) Text(sub, fontSize = 15.sp, color = Palette.Call.TextDim, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        if (ended) {
            val dur = if (c.connectTime > 0) PhoneText.duration(((c.endedAt.takeIf { it > 0 } ?: System.currentTimeMillis()) - c.connectTime).coerceAtLeast(0) / 1000) else null
            if (dur != null) Text(dur, style = MonoDigits.copy(fontSize = 22.sp), color = Palette.Call.TextDim, modifier = Modifier.padding(top = 14.dp))
        } else if (c.active && c.connectTime > 0) {
            var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(c.connectTime) {
                while (true) {
                    now = System.currentTimeMillis()
                    delay(500)
                }
            }
            // Sam licznik – duży, cyframi o stałej szerokości, bez tła i obramowania.
            Text(
                PhoneText.duration(((now - c.connectTime) / 1000).coerceAtLeast(0)),
                style = MonoDigits.copy(fontSize = 22.sp, letterSpacing = 1.sp),
                color = Color.White,
                modifier = Modifier.padding(top = 14.dp),
            )
        }
    }
}

/**
 * Stan połączenia jako mała etykieta wersalikami (jak nagłówki sekcji w aplikacji):
 * przygaszona biel, bursztyn – zawieszone, czerwień – koniec.
 */
@Composable
private fun StatusLabel(c: CallView, ended: Boolean) {
    val (text, color) = when {
        ended -> endReason(c.disconnect) to Palette.Record
        c.ringing -> stateText(c) to Palette.Call.TextDim
        c.held -> tr("Zawieszone") to Palette.Hold
        c.dialing || c.selectingAccount -> stateText(c) to Palette.Call.TextDim
        else -> tr("Rozmowa") to Palette.Call.TextDim
    }
    Text(
        text.uppercase(I18n.locale),
        color = color,
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.4.sp,
    )
}

private fun endReason(d: DisconnectCause?): String = when (d?.code) {
    DisconnectCause.BUSY -> tr("Zajęte")
    DisconnectCause.REJECTED -> tr("Odrzucone")
    DisconnectCause.MISSED -> tr("Nieodebrane")
    DisconnectCause.ERROR -> d.label?.toString()?.takeIf { it.isNotBlank() } ?: tr("Błąd połączenia")
    DisconnectCause.RESTRICTED -> tr("Połączenie zablokowane")
    else -> tr("Połączenie zakończone")
}

/** Dzwoni: suwak (w prawo – odbierz, w lewo – odrzuć) albo dwa przyciski; wiadomość i opcje drugiego połączenia. */
@Composable
private fun IncomingControls(c: CallView, others: List<CallView>, settings: AppSettings, onReplies: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        if (others.isNotEmpty()) {
            // Połączenie oczekujące podczas rozmowy: dwie drogi odebrania jako duże wiersze,
            // pod nimi odrzucenie i wiadomość.
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = 0.06f)).padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                WaitingOption(Icons.Rounded.PhonePaused, tr("Zawieś i odbierz"), tr("Obecna rozmowa poczeka"), primary = true) { CallManager.holdAndAnswer(c.call) }
                WaitingOption(Icons.Rounded.CallEnd, tr("Zakończ i odbierz"), tr("Obecna rozmowa się zakończy")) { CallManager.endAndAnswer(c.call) }
            }
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(36.dp), verticalAlignment = Alignment.Top) {
                CallPill(Icons.Rounded.CallEnd, tr("Odrzuć"), Palette.Record) { CallManager.reject(c.call) }
                CallTile(Icons.Rounded.Sms, tr("Wiadomość"), onClick = onReplies)
            }
            return@Column
        }
        var silenced by remember(c.call) { mutableStateOf(false) }
        // Akcje poboczne jako kafelki – te same co w widoku kontaktu.
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp), modifier = Modifier.padding(bottom = 26.dp)) {
            CallTile(
                Icons.AutoMirrored.Rounded.VolumeOff,
                if (silenced) tr("Wyciszono") else tr("Wycisz dzwonek"),
                on = silenced,
            ) {
                silenced = true
                CallManager.silenceRinger()
            }
            CallTile(Icons.Rounded.Sms, tr("Wiadomość"), onClick = onReplies)
        }
        // Z czytnikiem ekranu przesuwanie gałki jest niewygodne – zawsze dwa przyciski.
        if (settings.swipeToAnswer && !rememberTouchExploration()) {
            AnswerSlider(onAnswer = { CallManager.answer(c.call) }, onDecline = { CallManager.reject(c.call) })
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
                CallPill(Icons.Rounded.CallEnd, tr("Odrzuć"), Palette.Record) { CallManager.reject(c.call) }
                CallPill(Icons.Rounded.Call, tr("Odbierz"), Palette.Answer, glow = true) { CallManager.answer(c.call) }
            }
        }
    }
}

/** Jedna z dróg odebrania połączenia oczekującego: ikona, nazwa i krótki skutek. */
@Composable
private fun WaitingOption(icon: ImageVector, title: String, hint: String, primary: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .reactive(title, pressScale = 0.97f, onClick = onClick)
            .clip(RoundedCornerShape(22.dp))
            .background(if (primary) Color.White else Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (primary) Palette.Call.Ink else Color.White
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(if (primary) Palette.Answer else Color.White.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = fg, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(hint, color = fg.copy(alpha = 0.62f), fontSize = 12.sp)
        }
    }
}

/**
 * Główny przycisk ekranu rozmowy: szeroka pigułka jak przycisk połączenia w klawiaturze,
 * opcjonalnie z miękką poświatą w swoim kolorze; podpis pod spodem.
 */
@Composable
private fun CallPill(icon: ImageVector, label: String, color: Color, glow: Boolean = false, showLabel: Boolean = true, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .reactive(label, onClick = onClick)
                .drawBehind {
                    if (!glow) return@drawBehind
                    drawCircle(
                        Brush.radialGradient(listOf(color.copy(alpha = 0.32f), Color.Transparent), radius = size.width * 0.85f),
                        radius = size.width * 0.85f,
                    )
                }
                .size(width = 96.dp, height = 64.dp)
                .clip(RoundedCornerShape(50))
                .background(color),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(30.dp))
        }
        if (showLabel) {
            Spacer(Modifier.height(8.dp))
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Palette.Call.TextDim, modifier = Modifier.clearAndSetSemantics {})
        }
    }
}

/** Kafelek akcji w kształcie zaokrąglonego kwadratu (jak w widoku kontaktu); włączony – biały. */
@Composable
private fun CallTile(
    icon: ImageVector,
    label: String,
    on: Boolean = false,
    enabled: Boolean = true,
    longPressHint: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(if (on) Color.White else Color.White.copy(alpha = 0.1f), tween(180), label = "tileBg")
    val fg by animateColorAsState(if (on) Palette.Call.Ink else Color.White, tween(180), label = "tileFg")
    Column(
        Modifier
            .width(92.dp)
            .reactive(
                if (longPressHint) tr("{0} · przytrzymaj: wybór wyjścia dźwięku", label) else label,
                enabled,
                onLongPress,
                onClick = onClick,
            )
            .semantics { if (on) stateDescription = tr("włączone") },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(22.dp)).background(bg), contentAlignment = Alignment.Center) {
            AnimatedContent(
                targetState = icon,
                transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                label = "tileIcon",
            ) { ic -> Icon(ic, null, tint = fg, modifier = Modifier.size(28.dp)) }
            if (longPressHint) {
                // Mała strzałka w rogu: przytrzymanie otwiera wybór wyjścia dźwięku.
                Icon(
                    Icons.Rounded.ExpandMore,
                    null,
                    tint = fg.copy(alpha = 0.7f),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 4.dp).size(14.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (enabled || on) Palette.Call.TextDim else Palette.Call.TextFaint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** Czy działa TalkBack (eksploracja dotykiem); śledzi włączanie i wyłączanie w trakcie. */
@Composable
private fun rememberTouchExploration(): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    val am = remember { context.getSystemService(android.view.accessibility.AccessibilityManager::class.java) }
    var on by remember { mutableStateOf(am?.isTouchExplorationEnabled == true) }
    androidx.compose.runtime.DisposableEffect(am) {
        val l = android.view.accessibility.AccessibilityManager.TouchExplorationStateChangeListener { on = it }
        am?.addTouchExplorationStateChangeListener(l)
        onDispose { am?.removeTouchExplorationStateChangeListener(l) }
    }
    return on
}

/** Suwak odbierania: gałka na środku; przeciągnięcie do prawej krawędzi odbiera, do lewej – odrzuca. */
@Composable
private fun AnswerSlider(onAnswer: () -> Unit, onDecline: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val density = LocalDensity.current
    // Pasek sięga samych krawędzi ekranu – wychodzi poza boczny margines kolumny (20 dp).
    Column(
        Modifier.layout { m, c ->
            val extra = 40.dp.roundToPx()
            val w = c.maxWidth + extra
            val p = m.measure(c.copy(minWidth = w, maxWidth = w))
            layout(c.maxWidth, p.height) { p.place(-extra / 2, 0) }
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(76.dp)
            .clearAndSetSemantics {
                contentDescription = tr("Połączenie przychodzące. Przesuń w prawo, aby odebrać, w lewo, aby odrzucić")
                onClick(label = tr("Odbierz")) { onAnswer(); true }
                customActions = listOf(
                    CustomAccessibilityAction(tr("Odbierz")) { onAnswer(); true },
                    CustomAccessibilityAction(tr("Odrzuć")) { onDecline(); true },
                )
            }
            .background(Color.White.copy(alpha = 0.07f)),
        contentAlignment = Alignment.Center,
    ) {
        val knob = 64.dp
        val maxPx = with(density) { ((maxWidth - knob) / 2 - 6.dp).toPx() }
        val progress = (offset.value / maxPx).coerceIn(-1f, 1f)
        val hint = rememberInfiniteTransition(label = "hint")
        val shimmer by hint.animateFloat(0f, 1f, infiniteRepeatable(tween(1400)), label = "shimmer")
        val side = if (progress >= 0f) Palette.Answer else Palette.Record
        // Ślad gałki: tor wypełnia się kolorem od środka do gałki – widać, ile jeszcze zostało.
        Box(
            Modifier.fillMaxSize().drawBehind {
                val cx = size.width / 2
                val knobR = knob.toPx() / 2
                val x = cx + offset.value
                val left = minOf(cx, x) - knobR
                val right = maxOf(cx, x) + knobR
                drawRoundRect(
                    side.copy(alpha = 0.12f + 0.4f * kotlin.math.abs(progress)),
                    topLeft = Offset(left, 6.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(right - left, size.height - 12.dp.toPx()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                )
            },
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp), verticalAlignment = Alignment.CenterVertically) {
            SliderEnd(Icons.Rounded.CallEnd, Palette.Record, (-progress).coerceAtLeast(0f))
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center) {
                // Strzałki „płyną” od gałki ku obu krawędziom.
                for (i in 2 downTo 0) Chevron("‹", shimmer, i)
                Spacer(Modifier.width(knob + 8.dp))
                for (i in 0..2) Chevron("›", shimmer, i)
            }
            SliderEnd(Icons.Rounded.Call, Palette.Answer, progress.coerceAtLeast(0f))
        }
        val knobColor by animateColorAsState(
            when {
                progress > 0.05f -> Palette.Answer
                progress < -0.05f -> Palette.Record
                else -> Color.White
            },
            tween(140),
            label = "knob",
        )
        Box(
            Modifier
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .size(knob)
                .clip(CircleShape)
                .background(knobColor)
                .pointerInput(maxPx) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            val p = offset.value / maxPx
                            when {
                                p > 0.8f -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onAnswer()
                                }
                                p < -0.8f -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onDecline()
                                }
                            }
                            scope.launch { offset.animateTo(0f, tween(220)) }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f) } },
                    ) { change, drag ->
                        change.consume()
                        scope.launch { offset.snapTo((offset.value + drag).coerceIn(-maxPx, maxPx)) }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            // Słuchawka obraca się płynnie w „odłożoną”, gdy gałka idzie w lewo.
            Icon(
                Icons.Rounded.Call,
                tr("Odbierz lub odrzuć"),
                tint = if (progress in -0.05f..0.05f) Palette.Call.Ink else Color.White,
                modifier = Modifier.size(30.dp).graphicsLayer { rotationZ = 135f * (-progress).coerceAtLeast(0f) },
            )
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp)) {
        Text(tr("Odrzuć"), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Palette.Call.TextFaint, modifier = Modifier.clearAndSetSemantics {})
        Spacer(Modifier.weight(1f))
        Text(tr("Odbierz"), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Palette.Call.TextFaint, modifier = Modifier.clearAndSetSemantics {})
    }
    }
}

/** Cel na końcu paska – sama ikona bez tła; nabiera koloru, gdy gałka się zbliża ([near] 0–1). */
@Composable
private fun SliderEnd(icon: ImageVector, color: Color, near: Float) {
    val tint = androidx.compose.ui.graphics.lerp(color.copy(alpha = 0.75f), Color.White, near)
    Icon(icon, null, tint = tint, modifier = Modifier.size(26.dp).scale(1f + 0.2f * near))
}

/** Jedna strzałka podpowiedzi; [index] przesuwa fazę, więc trzy razem dają efekt „płynięcia”. */
@Composable
private fun Chevron(glyph: String, phase: Float, index: Int) {
    val a = 1f - (((phase * 3f) - index + 3f) % 3f) / 3f
    Text(glyph, color = Color.White.copy(alpha = 0.15f + 0.55f * a), fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 1.dp))
}

/** Trwa rozmowa: siatka przełączników i duży czerwony przycisk rozłączenia. */
@Composable
private fun OngoingControls(
    c: CallView,
    calls: List<CallView>,
    audio: CallAudioState?,
    onDialpad: () -> Unit,
    onRoutes: () -> Unit,
    onAddCall: () -> Unit,
    onMembers: () -> Unit,
    onRtt: () -> Unit,
) {
    val muted = audio?.isMuted == true
    val route = audio?.route ?: CallAudioState.ROUTE_EARPIECE
    val hasBt = audio != null && (audio.supportedRouteMask and CallAudioState.ROUTE_BLUETOOTH) != 0
    val two = calls.size > 1
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        val buttons = listOf(
            Toggle(if (muted) Icons.Rounded.MicOff else Icons.Rounded.Mic, tr("Wycisz"), muted, enabled = true) { CallManager.mute(!muted) },
            Toggle(Icons.Rounded.Dialpad, tr("Klawiatura"), false, onClick = onDialpad),
            Toggle(
                when (route) {
                    CallAudioState.ROUTE_BLUETOOTH -> Icons.Rounded.Bluetooth
                    CallAudioState.ROUTE_WIRED_HEADSET -> Icons.Rounded.Headset
                    else -> Icons.AutoMirrored.Rounded.VolumeUp
                },
                when (route) {
                    CallAudioState.ROUTE_BLUETOOTH -> audioDeviceName(audio) ?: tr("Bluetooth")
                    CallAudioState.ROUTE_WIRED_HEADSET -> tr("Słuchawki")
                    else -> tr("Głośnik")
                },
                route == CallAudioState.ROUTE_SPEAKER,
                // Dotknięcie zawsze włącza/wyłącza głośnik telefonu; przytrzymanie – wybór słuchawek Bluetooth i innych wyjść.
                onLongPress = if (hasBt || route == CallAudioState.ROUTE_WIRED_HEADSET) onRoutes else null,
            ) { CallManager.toggleSpeaker() },
            if (two && !c.conference) {
                Toggle(Icons.AutoMirrored.Rounded.CallMerge, tr("Scal"), false, enabled = calls.any { it.canMerge }) { CallManager.merge() }
            } else {
                Toggle(if (c.held) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (c.held) tr("Wznów") else tr("Zawieś"), c.held, enabled = c.canHold || c.held) { CallManager.toggleHold(c.call) }
            },
            if (two) {
                Toggle(Icons.Rounded.SwapCalls, tr("Zamień"), false) { CallManager.swap() }
            } else {
                Toggle(Icons.Rounded.AddIcCall, tr("Dodaj"), false, enabled = c.active, onClick = onAddCall)
            },
            if (c.conference) {
                Toggle(Icons.Rounded.Groups, tr("Uczestnicy"), false, onClick = onMembers)
            } else {
                // SMS do rozmówcy w trakcie rozmowy (np. adres albo numer konta).
                Toggle(Icons.Rounded.Sms, tr("Wiadomość"), false, enabled = c.number.isNotBlank()) {
                    runCatching {
                        context.startActivity(
                            android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.fromParts("smsto", c.number, null))
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                }
            },
        )
        val all = if (c.rttCapable || c.rtt) {
            buttons + Toggle(Icons.Rounded.Keyboard, tr("Tekst RTT"), c.rtt, onClick = onRtt)
        } else {
            buttons
        }
        // Przełączniki zebrane w jednym panelu – jak karty sekcji w aplikacji.
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(32.dp))
                .background(Color.White.copy(alpha = 0.05f))
                .padding(vertical = 10.dp),
        ) {
            all.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { t -> ToggleButton(t) }
                    repeat(3 - row.size) { Spacer(Modifier.width(92.dp)) }
                }
            }
        }
        Spacer(Modifier.height(26.dp))
        // Szeroka czerwona pigułka z poświatą – ten sam kształt co przycisk połączenia w klawiaturze.
        CallPill(Icons.Rounded.CallEnd, tr("Rozłącz"), Palette.Record, glow = true, showLabel = false) { CallManager.hangup(c.call) }
    }
}

/** Rozmowa tekstowa w czasie rzeczywistym: litery idą do rozmówcy już w trakcie pisania. */
@Composable
private fun RttPanel(c: CallView, onClose: () -> Unit) {
    val tick by CallManager.tick.collectAsState()
    val lines = remember(tick, c.call) { CallManager.rttTranscript(c.call) }
    var draft by remember(c.call) { mutableStateOf("") }
    fun commit() {
        if (draft.isBlank()) return
        CallManager.sendRtt(c.call, "\n")
        CallManager.rttCommitMine(c.call, draft)
        draft = ""
    }
    DarkDialog(
        tr("Rozmowa tekstowa (RTT)"),
        onDismiss = onClose,
        buttons = {
            if (c.rtt) PillButton(tr("Wyłącz RTT"), primary = false) {
                CallManager.stopRtt(c.call)
                onClose()
            }
            PillButton(tr("Zamknij"), primary = false, onClick = onClose)
        },
    ) {
        if (!c.rtt) {
            Text(tr("Czekam, aż sieć i rozmówca włączą RTT…"), color = Palette.Call.TextDim, fontSize = 13.sp)
        }
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        LaunchedEffect(lines.size) { if (lines.isNotEmpty()) listState.animateScrollToItem(lines.lastIndex) }
        androidx.compose.foundation.lazy.LazyColumn(
            Modifier.fillMaxWidth().height(260.dp),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(lines.size) { i ->
                val l = lines[i]
                Box(Modifier.fillMaxWidth(), contentAlignment = if (l.mine) Alignment.CenterEnd else Alignment.CenterStart) {
                    Text(
                        l.text.trimEnd('\n'),
                        fontSize = 15.sp,
                        color = if (l.mine) Palette.Call.Ink else Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (l.mine) Color.White else Color.White.copy(alpha = 0.1f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }
        DarkField(
            value = draft,
            onChange = { v ->
                if (!c.rtt) return@DarkField
                // Różnica względem poprzedniego tekstu: dopisane znaki albo backspace.
                val common = draft.commonPrefixWith(v).length
                val out = "\b".repeat(draft.length - common) + v.substring(common)
                if (v.endsWith("\n")) {
                    CallManager.sendRtt(c.call, out.dropLast(1))
                    draft = v.dropLast(1)
                    commit()
                } else {
                    CallManager.sendRtt(c.call, out)
                    draft = v
                }
            },
            label = tr("Pisz – rozmówca widzi każdą literę"),
            singleLine = false,
            trailing = {
                GlassIconButton(Icons.AutoMirrored.Rounded.Send, tr("Wyślij"), size = 36.dp, enabled = c.rtt && draft.isNotBlank()) { commit() }
            },
        )
    }
}

/** Rozmówca prosi o włączenie RTT. */
@Composable
private fun RttRequestDialog(onAccepted: () -> Unit) {
    val tick by CallManager.tick.collectAsState()
    remember(tick) { CallManager.rttRequest } ?: return
    DarkDialog(
        tr("Rozmowa tekstowa"),
        onDismiss = { CallManager.answerRttRequest(false) },
        buttons = {
            PillButton(tr("Odrzuć"), primary = false) { CallManager.answerRttRequest(false) }
            PillButton(tr("Włącz RTT")) {
                CallManager.answerRttRequest(true)
                onAccepted()
            }
        },
    ) {
        Text(tr("Rozmówca chce pisać w trakcie rozmowy (RTT). Głos nadal działa."), fontSize = 14.sp)
    }
}

/** Numer z „;”: przed wysłaniem dalszych cyfr (np. wewnętrznego) czekamy na zgodę. */
@Composable
private fun PostDialDialog() {
    val tick by CallManager.tick.collectAsState()
    val (_, digits) = remember(tick) { CallManager.postDial } ?: return
    DarkDialog(
        tr("Wysłać dalsze cyfry?"),
        onDismiss = { CallManager.answerPostDial(false) },
        buttons = {
            PillButton(tr("Nie"), primary = false) { CallManager.answerPostDial(false) }
            PillButton(tr("Wyślij")) { CallManager.answerPostDial(true) }
        },
    ) {
        Text(digits, style = MonoDigits.copy(fontSize = 22.sp), color = Palette.Fg, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Text(tr("Numer zawiera cyfry do wysłania po połączeniu, np. numer wewnętrzny."), color = Palette.TextDim, fontSize = 13.sp)
    }
}

private class Toggle(
    val icon: ImageVector,
    val label: String,
    val on: Boolean,
    val enabled: Boolean = true,
    val onLongPress: (() -> Unit)? = null,
    val onClick: () -> Unit,
)

@Composable
private fun ToggleButton(t: Toggle) {
    CallTile(
        t.icon,
        t.label,
        on = t.on,
        enabled = t.enabled,
        longPressHint = t.onLongPress != null,
        onLongPress = t.onLongPress,
        onClick = t.onClick,
    )
}

// Bez zgody na Bluetooth nazwa jest niedostępna – runCatching zostawia zwykłą etykietę.
@android.annotation.SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
private fun audioDeviceName(a: CallAudioState?): String? =
    runCatching { a?.activeBluetoothDevice?.name }.getOrNull()

/** Wybór wyjścia dźwięku: słuchawka, głośnik, przewodowe, urządzenia Bluetooth. */
@Composable
private fun AudioRouteDialog(a: CallAudioState, onDismiss: () -> Unit) {
    DarkDialog(tr("Dźwięk rozmowy"), onDismiss = onDismiss, buttons = { PillButton(tr("Zamknij"), primary = false, onClick = onDismiss) }) {
        Column(Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.06f))) {
            val mask = a.supportedRouteMask
            if (mask and CallAudioState.ROUTE_EARPIECE != 0) {
                RouteRow(Icons.Rounded.PhoneAndroid, tr("Słuchawka telefonu"), a.route == CallAudioState.ROUTE_EARPIECE) {
                    CallManager.route(CallAudioState.ROUTE_EARPIECE)
                    onDismiss()
                }
            }
            if (mask and CallAudioState.ROUTE_WIRED_HEADSET != 0) {
                RouteRow(Icons.Rounded.Headset, tr("Słuchawki przewodowe"), a.route == CallAudioState.ROUTE_WIRED_HEADSET) {
                    CallManager.route(CallAudioState.ROUTE_WIRED_HEADSET)
                    onDismiss()
                }
            }
            RouteRow(Icons.AutoMirrored.Rounded.VolumeUp, tr("Głośnik"), a.route == CallAudioState.ROUTE_SPEAKER) {
                CallManager.route(CallAudioState.ROUTE_SPEAKER)
                onDismiss()
            }
            @Suppress("DEPRECATION")
            val devices = runCatching { a.supportedBluetoothDevices.toList() }.getOrDefault(emptyList())
            if (devices.isEmpty() && mask and CallAudioState.ROUTE_BLUETOOTH != 0) {
                RouteRow(Icons.Rounded.Bluetooth, tr("Bluetooth"), a.route == CallAudioState.ROUTE_BLUETOOTH) {
                    CallManager.route(CallAudioState.ROUTE_BLUETOOTH)
                    onDismiss()
                }
            }
            devices.forEach { dev ->
                @Suppress("DEPRECATION", "MissingPermission")
                val active = a.route == CallAudioState.ROUTE_BLUETOOTH && runCatching { a.activeBluetoothDevice?.address == dev.address }.getOrDefault(false)
                @Suppress("MissingPermission")
                val name = runCatching { dev.name }.getOrNull() ?: tr("Urządzenie Bluetooth")
                RouteRow(Icons.Rounded.Bluetooth, name, active) {
                    CallManager.bluetooth(dev)
                    onDismiss()
                }
            }
        }
    }
}

@Composable
private fun RouteRow(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    ActionRow(icon, label, if (active) tr("Używane teraz") else null, onClick = onClick)
}

/** Klawiatura w trakcie rozmowy: wysyła tony DTMF (infolinie, poczta głosowa). */
@Composable
private fun InCallDialpad(c: CallView, settings: AppSettings, onClose: () -> Unit) {
    var typed by remember { mutableStateOf(CallManager.dtmfHistory) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .background(Palette.Call.Panel)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            typed.ifEmpty { " " },
            color = Color.White,
            fontSize = 28.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.StartEllipsis,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            textAlign = TextAlign.Center,
        )
        Keypad(
            haptics = settings.keypadVibrate,
            onKey = { k ->
                CallManager.dtmf(c.call, k)
                typed += k
            },
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            PillButton(tr("Ukryj klawiaturę"), primary = false, onClick = onClose)
            CallPill(Icons.Rounded.CallEnd, tr("Rozłącz"), Palette.Record, showLabel = false) { CallManager.hangup(c.call) }
        }
    }
}
