package com.blacksingularities.opencall

import com.blacksingularities.opencall.ai.AiScreening
import com.blacksingularities.opencall.data.AppSettings
import com.blacksingularities.opencall.data.BackupData
import com.blacksingularities.opencall.data.CallNote
import com.blacksingularities.opencall.data.CallNotes
import com.blacksingularities.opencall.data.ContactDraft
import com.blacksingularities.opencall.data.DraftField
import com.blacksingularities.opencall.data.ImportIndex
import com.blacksingularities.opencall.data.TextCharset
import com.blacksingularities.opencall.data.restoredOnto
import com.blacksingularities.opencall.data.withoutDevice
import com.blacksingularities.opencall.reminders.Callback
import com.blacksingularities.opencall.reminders.CallbackReminders
import java.nio.charset.Charset
import java.util.Calendar
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private fun person(given: String, phones: List<String> = emptyList(), emails: List<String> = emptyList(), family: String = "") =
        ContactDraft(given = given, family = family, phones = phones.map { DraftField(it, 2) }, emails = emails.map { DraftField(it, 1) })

    @Test
    fun dataRoundTrip() {
        val data = BackupData(
            AppSettings(blockHidden = true, blockRules = listOf("0700"), speedDial = mapOf(2 to "600100200")),
            listOf("+48221112233"),
            listOf(CallNote(1, "600100200", "Oddać książkę\n\"jutro\"", 5L)),
        )
        assertEquals(data, BackupData.decode(JSONObject(data.encode().toString())))
    }

    @Test
    fun restoreKeepsThisPhonesSimAndForwarding() {
        val now = AppSettings(defaultSim = "sim-tu", backupFolder = "content://tu", onboardingDone = true, ai = AiScreening(forwardingOn = true, forwardedNumber = "+48111222333"))
        val old = AppSettings(blockUnknown = true, defaultSim = "sim-tam", contactSim = mapOf("k" to "sim-tam"), backupFolder = "content://tam", ai = AiScreening(ownNumber = "+48600100200"))
        val r = old.restoredOnto(now)
        assertTrue(r.blockUnknown)
        assertEquals("sim-tu", r.defaultSim)
        assertTrue(r.contactSim.isEmpty())
        assertEquals("content://tu", r.backupFolder)
        assertTrue(r.ai.forwardingOn)
        assertEquals("+48111222333", r.ai.forwardedNumber)
        assertEquals("+48600100200", r.ai.ownNumber)
    }

    @Test
    fun newPhoneForgetsDeviceSettings() {
        val s = AppSettings(blockHidden = true, defaultSim = "x", contactSim = mapOf("k" to "x"), backupFolder = "f", ai = AiScreening(enabled = true, forwardingOn = true, agentNumber = "1", forwardedNumber = "1")).withoutDevice()
        assertNull(s.defaultSim)
        assertTrue(s.contactSim.isEmpty())
        assertEquals("", s.backupFolder)
        assertFalse(s.ai.forwardingOn)
        assertFalse(s.ai.ready)
        assertTrue(s.blockHidden)
    }

    @Test
    fun notesAreMergedWithoutDuplicates() {
        val a = CallNote(1, "600", "a", 1)
        val merged = CallNotes.merge(listOf(a), listOf(a.copy(id = 9), CallNote(1, "600", "b", 2)))
        assertEquals(listOf("a", "b"), merged.map { it.text })
        assertEquals(2, merged.map { it.id }.toSet().size)
        assertTrue(CallNotes.decode("zepsute").isEmpty())
    }

    @Test
    fun importSkipsWhatIsAlreadyThere() {
        val index = ImportIndex().apply {
            add("Łukasz Kowalski", listOf("+48 600 100 200", "221234567"), listOf("l@example.com"))
            add("Sama Nazwa", emptyList(), emptyList())
        }
        assertTrue(index.contains(person("Łukasz", listOf("600100200"), family = "Kowalski")))
        assertTrue(index.contains(person("Kowalski, Łukasz", listOf("600-100-200"))))
        assertFalse(index.contains(person("Łukasz", listOf("600100201"), family = "Kowalski")))
        assertTrue(index.contains(person("Łukasz", emails = listOf("L@example.com"), family = "Kowalski")))
        assertFalse(index.contains(person("Łukasz", emails = listOf("inny@example.com"), family = "Kowalski")))
        assertTrue(index.contains(person("Sama Nazwa")))
        assertFalse(index.contains(person("Nowa")))
        index.add("+48 600-300-400", listOf("+48600300400"), emptyList())
        assertTrue(index.contains(person("", listOf("600 300 400"))))
        val fresh = person("Nowa")
        index.add(fresh)
        assertTrue(index.contains(fresh))
    }

    @Test
    fun charsetIsRecognized() {
        val text = "BEGIN:VCARD\r\nFN:Zażółć gęślą jaźń\r\n"
        fun check(bytes: ByteArray, expected: String) = assertEquals(expected, TextCharset.detect(bytes.inputStream()).name())
        check(text.toByteArray(), "UTF-8")
        check("\uFEFF$text".toByteArray(), "UTF-8")
        check("\uFEFF$text".toByteArray(Charsets.UTF_16LE), "UTF-16LE")
        check("\uFEFF$text".toByteArray(Charsets.UTF_16BE), "UTF-16BE")
        check(text.toByteArray(Charsets.UTF_16LE), "UTF-16LE")
        check(text.toByteArray(Charsets.UTF_16BE), "UTF-16BE")
        check(text.toByteArray(Charset.forName("windows-1250")), "windows-1250")
        check(ByteArray(0), "UTF-8")
        // Znak dwubajtowy na granicy bufora 64 KiB nie może udawać błędu.
        check(("a".repeat(65_535) + "ż" + "b".repeat(10)).toByteArray(), "UTF-8")
        check(("a".repeat(200_000)).toByteArray() + 0xBF.toByte(), "windows-1250")
    }

    @Test
    fun callbacksRoundTripAndTomorrow() {
        val list = listOf(Callback("600100200", "Jan", 5), Callback("112", null, 9))
        assertEquals(list, CallbackReminders.decode(CallbackReminders.encode(list)))
        val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 31, 23, 30) }.timeInMillis
        val c = Calendar.getInstance().apply { timeInMillis = CallbackReminders.tomorrowMorning(now) }
        assertArrayEquals(intArrayOf(2027, 0, 1, 9, 0), intArrayOf(c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)))
    }
}
