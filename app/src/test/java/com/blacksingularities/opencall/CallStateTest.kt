package com.blacksingularities.opencall

import android.telecom.Call
import android.telecom.CallAudioState
import com.blacksingularities.opencall.call.CallPriority
import com.blacksingularities.opencall.call.ScreeningService
import com.blacksingularities.opencall.call.proximityWanted
import com.blacksingularities.opencall.data.usableSim
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallStateTest {
    @Test
    fun callWaitingForSimIsShown() {
        assertEquals(0, CallPriority.primaryIndex(listOf(Call.STATE_SELECT_PHONE_ACCOUNT)))
        // Pytanie o kartę wyprzedza trwającą rozmowę, ale nie dzwoniące połączenie.
        assertEquals(1, CallPriority.primaryIndex(listOf(Call.STATE_ACTIVE, Call.STATE_SELECT_PHONE_ACCOUNT)))
        assertEquals(1, CallPriority.primaryIndex(listOf(Call.STATE_SELECT_PHONE_ACCOUNT, Call.STATE_RINGING)))
        assertEquals(1, CallPriority.primaryIndex(listOf(Call.STATE_HOLDING, Call.STATE_DIALING)))
        assertEquals(-1, CallPriority.primaryIndex(listOf(Call.STATE_DISCONNECTED)))
        assertEquals(-1, CallPriority.primaryIndex(emptyList()))
    }

    @Test
    fun proximityOnlyDuringCallAtEar() {
        val ear = CallAudioState.ROUTE_EARPIECE
        assertTrue(proximityWanted(true, Call.STATE_ACTIVE, ear))
        assertTrue(proximityWanted(true, Call.STATE_DIALING, ear))
        assertFalse("po rozmowie", proximityWanted(true, null, ear))
        assertFalse(proximityWanted(true, Call.STATE_RINGING, ear))
        assertFalse(proximityWanted(true, Call.STATE_SELECT_PHONE_ACCOUNT, ear))
        assertFalse(proximityWanted(true, Call.STATE_ACTIVE, CallAudioState.ROUTE_SPEAKER))
        assertFalse(proximityWanted(false, Call.STATE_ACTIVE, ear))
    }

    @Test
    fun codesAreNotEmergencyNumbers() {
        assertEquals("112", com.blacksingularities.opencall.call.Dialer.emergencyCandidate("112"))
        assertEquals("112", com.blacksingularities.opencall.call.Dialer.emergencyCandidate(" 1 12 "))
        assertNull(com.blacksingularities.opencall.call.Dialer.emergencyCandidate("*112#"))
        assertNull(com.blacksingularities.opencall.call.Dialer.emergencyCandidate("*#997#"))
        assertNull(com.blacksingularities.opencall.call.Dialer.emergencyCandidate("+48112"))
        assertNull(com.blacksingularities.opencall.call.Dialer.emergencyCandidate("600100200"))
    }

    @Test
    fun removedSimIsNotUsed() {
        assertEquals("a", usableSim("a", listOf("a", "b")))
        assertNull(usableSim("stara", listOf("a", "b")))
        assertNull(usableSim(null, listOf("a")))
        assertEquals("a", usableSim("a", emptyList()))
    }

    @Test
    fun uncheckedNumberIsNotUnknown() {
        assertTrue(ScreeningService.isUnknown(known = false))
        assertFalse(ScreeningService.isUnknown(known = true))
        assertFalse("brak dostępu do kontaktów", ScreeningService.isUnknown(known = null))
    }

    /** `Call.Details.getState()` jest dopiero od API 31, a aplikacja działa od 29. */
    @Test
    fun callStateIsReadOnlyThroughCompat() {
        val bad = File("src/main/java").walkTopDown()
            .filter { it.extension == "kt" && it.name != "CallState.kt" && "details.state" in it.readText() }
            .map { it.name }.toList()
        assertTrue("Użyj Call.stateCompat: $bad", bad.isEmpty())
    }
}
