package com.blacksingularities.opencall

import com.blacksingularities.opencall.data.ContactDraft
import com.blacksingularities.opencall.data.ContactPart
import com.blacksingularities.opencall.data.DraftField
import com.blacksingularities.opencall.data.mergeDrafts
import com.blacksingularities.opencall.data.readOnlyAccount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactDraftTest {
    private val opened = ContactDraft(
        id = 1, rawContactId = 2, given = "Jan", note = "pierwsza", organization = "Firma",
        phones = listOf(DraftField("600100200", 2)), birthday = "1990-01-01",
    ).let { it.copy(original = it) }

    @Test
    fun onlyEditedPartsAreRewritten() {
        assertEquals(emptySet<ContactPart>(), opened.changedParts())
        assertEquals(setOf(ContactPart.PHONE), opened.copy(phones = opened.phones + DraftField("500100200", 1)).changedParts())
        assertEquals(setOf(ContactPart.NOTE), opened.copy(note = "").changedParts())
        assertEquals(setOf(ContactPart.EVENT), opened.copy(birthday = "").changedParts())
        assertEquals(setOf(ContactPart.WORK, ContactPart.NAME), opened.copy(title = "Szef", family = "Nowak").changedParts())
    }

    @Test
    fun newContactWritesEverything() {
        assertEquals(ContactPart.entries.toSet(), ContactDraft(given = "Jan").changedParts())
    }

    @Test
    fun mergeCollectsAllLinkedEntries() {
        val google = ContactDraft(given = "Jan", phones = listOf(DraftField("+48 600 100 200", 2)), note = "z Google")
        val phone = ContactDraft(
            given = "Janek", organization = "Firma", note = "z telefonu", birthday = "1990-01-01",
            phones = listOf(DraftField("600100200", 1), DraftField("221234567", 3)),
            emails = listOf(DraftField("jan@example.com", 1)),
        )
        val m = mergeDrafts(listOf(google, phone, ContactDraft()))!!
        assertEquals("Jan", m.given)
        assertEquals(listOf("+48 600 100 200", "221234567"), m.phones.map { it.value })
        assertEquals("jan@example.com", m.emails.single().value)
        assertEquals("Firma", m.organization)
        assertEquals("1990-01-01", m.birthday)
        assertEquals("z Google\nz telefonu", m.note)
        assertNull(mergeDrafts(emptyList()))
    }

    @Test
    fun messengerAccountsAreReadOnly() {
        assertTrue(readOnlyAccount("com.whatsapp"))
        assertFalse(readOnlyAccount("com.google"))
        assertFalse(readOnlyAccount(null))
    }
}
