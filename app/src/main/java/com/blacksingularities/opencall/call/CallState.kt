package com.blacksingularities.opencall.call

import android.os.Build
import android.telecom.Call
import android.telecom.CallAudioState

/**
 * Stan połączenia na każdej obsługiwanej wersji: `Call.Details.getState()` istnieje dopiero od
 * Androida 12 (API 31), a starsze telefony wywracałyby się na nim przy każdym połączeniu.
 */
@Suppress("DEPRECATION")
internal val Call.stateCompat: Int
    get() = if (Build.VERSION.SDK_INT >= 31) details.state else state

/** Które połączenie jest na pierwszym planie; wybór karty SIM wyprzedza rozmowy, bo czeka na użytkownika. */
internal object CallPriority {
    private val dialing = setOf(Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_PULLING_CALL)

    /** Indeks najważniejszego stanu albo -1, gdy żaden nie nadaje się do pokazania. */
    fun primaryIndex(states: List<Int>): Int {
        val order = listOf<(Int) -> Boolean>(
            { it == Call.STATE_RINGING },
            { it == Call.STATE_SELECT_PHONE_ACCOUNT },
            { it in dialing },
            { it == Call.STATE_ACTIVE },
            { it == Call.STATE_HOLDING },
        )
        return order.firstNotNullOfOrNull { match -> states.indexOfFirst(match).takeIf { it >= 0 } } ?: -1
    }
}

/** Czy czujnik zbliżeniowy ma wygaszać ekran: tylko trwające połączenie słuchane przy uchu. */
internal fun proximityWanted(enabled: Boolean, primaryState: Int?, audioRoute: Int?): Boolean =
    enabled && primaryState != null && primaryState != Call.STATE_RINGING && primaryState != Call.STATE_SELECT_PHONE_ACCOUNT &&
        audioRoute == CallAudioState.ROUTE_EARPIECE
