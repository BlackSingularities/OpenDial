package com.blacksingularities.opencall.ui

import android.content.ContentValues
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.provider.VoicemailContract
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.blacksingularities.opencall.i18n.tr

/**
 * Odsłuch poczty głosowej z rejestru połączeń. Nagrania pobiera systemowa usługa wizualnej
 * poczty głosowej (gdy operator ją obsługuje); domyślny dialer ma do nich dostęp.
 */
object VoicemailPlayer {
    /** Wpis rejestru, którego nagranie właśnie gra – przycisk zmienia się na „Zatrzymaj”. */
    var playingId by mutableStateOf<Long?>(null)
        private set
    var positionMs by mutableIntStateOf(0)
        private set
    var durationMs by mutableIntStateOf(0)
        private set

    /** Głośnik telefonu (domyślnie) albo słuchawka przy uchu. */
    var speaker by mutableStateOf(true)
        private set
    private var player: MediaPlayer? = null
    private var prepared = false
    private var source: Pair<Context, Uri>? = null

    fun toggle(context: Context, id: Long, uri: String) {
        if (playingId == id) {
            stop()
            return
        }
        val app = context.applicationContext
        val target = Uri.parse(uri)
        if (start(app, target, 0)) {
            playingId = id
            markRead(app, target)
        }
    }

    private fun start(app: Context, target: Uri, from: Int): Boolean {
        stop()
        val mp = MediaPlayer()
        return runCatching {
            // Droga dźwięku zależy od rodzaju: „media” gra z głośnika, „rozmowa” ze słuchawki.
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(if (speaker) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            mp.setDataSource(app, target)
            if (!speaker) {
                app.getSystemService(AudioManager::class.java)?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                    ?.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }?.let { mp.setPreferredDevice(it) }
            }
            mp.setOnCompletionListener { stop() }
            mp.setOnErrorListener { _, _, _ ->
                stop()
                true
            }
            mp.setOnPreparedListener {
                prepared = true
                durationMs = it.duration.coerceAtLeast(0)
                if (from > 0) it.seekTo(from)
                it.start()
            }
            mp.prepareAsync()
            player = mp
            source = app to target
            positionMs = from
        }.onFailure {
            mp.release()
            Toast.makeText(app, tr("Nie można odtworzyć nagrania"), Toast.LENGTH_SHORT).show()
        }.isSuccess
    }

    /** Odświeża pozycję suwaka; wołane przez widoczny odtwarzacz. */
    fun tick() {
        if (prepared) runCatching { player?.let { positionMs = it.currentPosition } }
    }

    fun seek(ms: Int) {
        if (!prepared) return
        positionMs = ms
        runCatching { player?.seekTo(ms) }
    }

    /** Zmiana głośnik / słuchawka w trakcie: odtwarzanie rusza od tego samego miejsca. */
    fun toggleSpeaker() {
        speaker = !speaker
        val id = playingId ?: return
        val (app, target) = source ?: return
        if (start(app, target, positionMs)) playingId = id
    }

    fun stop() {
        player?.let { p -> runCatching { p.stop() }; p.release() }
        player = null
        prepared = false
        source = null
        playingId = null
        positionMs = 0
        durationMs = 0
    }

    private fun markRead(context: Context, uri: Uri) {
        runCatching {
            context.contentResolver.update(uri, ContentValues().apply { put(VoicemailContract.Voicemails.IS_READ, 1) }, null, null)
        }
    }
}
