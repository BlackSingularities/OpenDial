@file:Suppress("DEPRECATION") // Im.PROTOCOL_* – nadal jedyny sposób zapisu komunikatorów w ContactsContract.

package com.blacksingularities.opencall.data

import android.content.ContentProviderOperation
import android.content.ContentUris
import android.content.ContentValues
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.GroupMembership
import android.provider.ContactsContract.CommonDataKinds.Im
import android.provider.ContactsContract.CommonDataKinds.Nickname
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.Photo
import android.provider.ContactsContract.CommonDataKinds.Relation
import android.provider.ContactsContract.CommonDataKinds.SipAddress
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.CommonDataKinds.Website
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.Groups
import android.provider.ContactsContract.RawContacts

/**
 * Zapis kontaktu: formularz z surowego kontaktu, zapis pól obsługiwanych przez formularz,
 * przenoszenie do innego konta i nowe grupy.
 */
internal class ContactWriter(private val repo: ContactsRepo, private val reader: ContactReader) {
    private val cr get() = repo.resolver
    private val sim get() = repo.sim

    private fun details(id: Long) = reader.details(id)
    private fun groups(account: AccountRef?) = reader.groups(account)
    private fun rawContacts(contactId: Long) = reader.rawContacts(contactId)
    private fun accountOf(rawId: Long) = repo.accountOf(rawId)
    private fun simKeyOf(rawId: Long) = repo.simKeyOf(rawId)

    /** Nowa grupa w koncie; zwraca jej id. */
    fun createGroup(account: AccountRef?, title: String): Long? = runCatching {
        val values = ContentValues().apply {
            put(Groups.TITLE, title.trim())
            put(Groups.GROUP_VISIBLE, 1)
            if (account != null && !account.local && !account.sim) {
                put(Groups.ACCOUNT_TYPE, account.type)
                put(Groups.ACCOUNT_NAME, account.name)
            }
        }
        cr.insert(Groups.CONTENT_URI, values)?.let { ContentUris.parseId(it) }
    }.getOrNull()

    /**
     * Formularz edycji: wpis z konta, które przyjmuje zmiany. Karta SIM (tylko nazwa i numer) – gdy innego
     * wpisu nie ma; komunikatory (tylko do odczytu) na końcu.
     */
    fun draft(id: Long): ContactDraft? {
        val d = details(id) ?: return null
        val cards = sim.cards()
        val raws = d.rawContactIds.map { it to (accountOf(it) ?: (null to null)) }
        fun onSim(account: Pair<String?, String?>) = account.first?.let { t -> account.second?.let { n -> sim.isSimAccount(t, n, cards) } } == true
        val phoneRaws = raws.filter { !onSim(it.second) }
        val editable = phoneRaws.firstOrNull { !readOnlyAccount(it.second.first) }
        if (editable == null) simDraft(id, raws.filter { onSim(it.second) }, cards)?.let { return it }
        val (rawId, owner) = editable ?: phoneRaws.firstOrNull() ?: return null
        val account = AccountRef(owner.first, owner.second)
        val draft = readRaw(
            rawId,
            ContactDraft(
                id = id,
                rawContactId = rawId,
                account = account,
                originalAccount = account,
                starred = d.starred,
                ringtone = d.customRingtone,
                sendToVoicemail = d.sendToVoicemail,
                linkedCount = raws.size - 1,
            ),
        )
        return draft.copy(original = draft)
    }

    /** Kontakt z karty SIM: edycja tylko nazwy i numeru, zapis na kartę. */
    private fun simDraft(id: Long, raws: List<Pair<Long, Pair<String?, String?>>>, cards: List<SimRepo.Card>): ContactDraft? =
        raws.firstNotNullOfOrNull { (r, owner) ->
            val (type, name) = owner
            val card = cards.firstOrNull { it.accountType == type && it.accountName == name } ?: cards.singleOrNull()
                ?: return@firstNotNullOfOrNull null
            val (simName, simNumber) = simKeyOf(r)
            ContactDraft(
                id = id,
                rawContactId = r,
                given = simName,
                phones = listOf(DraftField(simNumber, Phone.TYPE_MOBILE)),
                account = AccountRef(type, name, simSubId = card.subscriptionId, simSlot = card.slot),
                simOriginal = simName to simNumber,
            )
        }

    /** Dane ze wszystkich połączonych wpisów, z każdą notatką – do udostępniania i kopii, nie do zapisu. */
    fun fullDraft(id: Long): ContactDraft? {
        val d = details(id) ?: return null
        val photo = d.rawContactIds.firstNotNullOfOrNull { photoBytes(it) }
        return mergeDrafts(d.rawContactIds.map { readRaw(it, ContactDraft(id = id), allNotes = true) })?.copy(
            groupNames = d.groups,
            photo = photo,
            photoChanged = photo != null,
            starred = d.starred,
            // Adres kanoniczny niesie tytuł dzwonka, więc inny telefon odnajdzie ten sam dźwięk albo żaden.
            ringtone = d.customRingtone?.let { r -> runCatching { cr.canonicalize(Uri.parse(r))?.toString() }.getOrNull() ?: r },
            sendToVoicemail = d.sendToVoicemail,
        )
    }

    /**
     * Zapis kontaktu z pliku do [account]: grupy po nazwach (brakujące powstają), zdjęcie zmniejszone do
     * rozmiaru, który przyjmuje baza, a dzwonek tylko wtedy, gdy jest w tym telefonie.
     */
    fun saveImported(d: ContactDraft, account: AccountRef?, groupIds: MutableMap<String, Long>, shrink: (ByteArray) -> ByteArray?): Long? {
        if (groupIds.isEmpty()) groups(account).forEach { groupIds[it.title.lowercase()] = it.id }
        val ids = d.groupNames.mapNotNull { n -> groupIds[n.lowercase()] ?: createGroup(account, n)?.also { groupIds[n.lowercase()] = it } }
        val photo = d.photo?.let(shrink)
        val ringtone = d.ringtone?.let { r ->
            runCatching {
                val uri = cr.uncanonicalize(Uri.parse(r)) ?: return@runCatching null
                cr.openAssetFileDescriptor(uri, "r")?.use { uri.toString() }
            }.getOrNull()
        }
        return save(d.copy(account = account, groups = ids.toSet(), photo = photo, photoChanged = photo != null, ringtone = ringtone))
    }

    /** Wypełnia [base] danymi surowego kontaktu. Z wierszy jednokrotnych formularz pokazuje pierwszy, resztę pamięta w keepRows. */
    private fun readRaw(rawId: Long, base: ContactDraft, allNotes: Boolean = false): ContactDraft {
        var draft = base
        val account = base.account
        cr.query(Data.CONTENT_URI, dataProjection + Data._ID, "${Data.RAW_CONTACT_ID}=?", arrayOf(rawId.toString()), Data._ID)?.use { c ->
            val seen = HashSet<String>()
            val keep = LinkedHashSet<Long>()
            /** Pierwszy wiersz danego rodzaju trafia do formularza, kolejne zostają w bazie bez zmian. */
            fun first(kind: String): Boolean = seen.add(kind).also { if (!it) keep.add(c.getLong(dataProjection.size)) }
            val phones = ArrayList<DraftField>()
            val emails = ArrayList<DraftField>()
            val addresses = ArrayList<PostalField>()
            val sites = ArrayList<DraftField>()
            val events = ArrayList<DraftField>()
            val relations = ArrayList<DraftField>()
            val ims = ArrayList<DraftField>()
            val sips = ArrayList<DraftField>()
            val memberOf = LinkedHashSet<Long>()
            while (c.moveToNext()) {
                val v = c.getString(1) ?: ""
                val type = c.getInt(2)
                val label = c.getString(3)
                val primary = c.getInt(12) != 0 || c.getInt(13) != 0
                when (c.getString(0)) {
                    StructuredName.CONTENT_ITEM_TYPE -> if (first("name")) draft = draft.copy(
                        given = c.str(2),
                        family = c.str(3),
                        prefix = c.str(4),
                        middle = c.str(5),
                        suffix = c.str(6),
                        phoneticGiven = c.str(7),
                        phoneticMiddle = c.str(8),
                        phoneticFamily = c.str(9),
                    ).let { if (it.displayName.isBlank() && v.isNotBlank()) it.copy(given = v) else it }
                    Phone.CONTENT_ITEM_TYPE -> phones.add(DraftField(v, type, label, primary))
                    Email.CONTENT_ITEM_TYPE -> emails.add(DraftField(v, type, label, primary))
                    StructuredPostal.CONTENT_ITEM_TYPE -> c.postal().takeIf { !it.isBlank }?.let { addresses.add(it) }
                    Website.CONTENT_ITEM_TYPE -> sites.add(DraftField(v, type, label))
                    Organization.CONTENT_ITEM_TYPE -> if (first("work")) draft = draft.copy(
                        organization = v,
                        title = c.str(4),
                        department = c.str(5),
                        jobDescription = c.str(6),
                    )
                    Nickname.CONTENT_ITEM_TYPE -> if (first("nickname")) draft = draft.copy(nickname = v)
                    Note.CONTENT_ITEM_TYPE -> if (first("note")) {
                        draft = draft.copy(note = v)
                    } else if (allNotes && v.isNotBlank()) {
                        draft = draft.copy(note = draft.note + "\n" + v)
                    }
                    Event.CONTENT_ITEM_TYPE -> if (type != Event.TYPE_BIRTHDAY) {
                        events.add(DraftField(v, type, label))
                    } else if (first("birthday")) {
                        draft = draft.copy(birthday = v)
                    }
                    Relation.CONTENT_ITEM_TYPE -> relations.add(DraftField(v, type, label))
                    Im.CONTENT_ITEM_TYPE -> ims.add(DraftField(v, c.getString(5)?.toIntOrNull() ?: ContactKinds.IM_CUSTOM, c.getString(6)))
                    SipAddress.CONTENT_ITEM_TYPE -> sips.add(DraftField(v, type, label))
                    GroupMembership.CONTENT_ITEM_TYPE -> v.toLongOrNull()?.let { memberOf.add(it) }
                }
            }
            // Tylko grupy pokazywane w formularzu – członkostwa w grupach systemowych zostają nietknięte.
            val editable = groups(account).map { it.id }.toSet()
            val shownGroups = memberOf.filter { it in editable }.toSet()
            draft = draft.copy(
                phones = phones.ifEmpty { listOf(DraftField("", Phone.TYPE_MOBILE)) },
                emails = emails,
                addresses = addresses,
                websites = sites,
                events = events,
                relations = relations,
                ims = ims,
                sip = sips,
                groups = shownGroups,
                originalGroups = shownGroups,
                keepRows = keep,
            )
        }
        return draft
    }

    /**
     * Typy danych zapisywane przez formularz. Przy edycji podmieniane są tylko te, które użytkownik
     * zmienił ([ContactDraft.changedParts]). Wszystko inne w surowym kontakcie (np. wpisy komunikatorów,
     * własne typy innych programów) zostaje nietknięte. Grupy są zmieniane różnicowo, a zdjęcie tylko po zmianie.
     */
    private fun mimeOf(p: ContactPart): String = when (p) {
        ContactPart.NAME -> StructuredName.CONTENT_ITEM_TYPE
        ContactPart.PHONE -> Phone.CONTENT_ITEM_TYPE
        ContactPart.EMAIL -> Email.CONTENT_ITEM_TYPE
        ContactPart.ADDRESS -> StructuredPostal.CONTENT_ITEM_TYPE
        ContactPart.WEBSITE -> Website.CONTENT_ITEM_TYPE
        ContactPart.WORK -> Organization.CONTENT_ITEM_TYPE
        ContactPart.NICKNAME -> Nickname.CONTENT_ITEM_TYPE
        ContactPart.NOTE -> Note.CONTENT_ITEM_TYPE
        ContactPart.EVENT -> Event.CONTENT_ITEM_TYPE
        ContactPart.RELATION -> Relation.CONTENT_ITEM_TYPE
        ContactPart.IM -> Im.CONTENT_ITEM_TYPE
        ContactPart.SIP -> SipAddress.CONTENT_ITEM_TYPE
    }

    /** Zapis kontaktu: nowy surowy kontakt, podmiana pól zarządzanych przez formularz albo przeniesienie do innego konta. Nieudany zapis rzuca wyjątek. Zwraca id kontaktu (null, gdy zapisano, ale system jeszcze go nie nadał). */
    fun save(d: ContactDraft): Long? {
        if (d.moving) return move(d)
        val (rawId, contactId) = write(d)
        checkNotNull(rawId) { "Nie zapisano kontaktu" }
        if (contactId != null) applyOptions(contactId, d)
        repo.clearCache()
        return contactId
    }

    /** Ulubiony, dzwonek i poczta głosowa z formularza – to kolumny kontaktu, nie surowego kontaktu. */
    private fun applyOptions(contactId: Long, d: ContactDraft) {
        runCatching {
            cr.update(
                ContentUris.withAppendedId(Contacts.CONTENT_URI, contactId),
                ContentValues().apply {
                    put(Contacts.STARRED, if (d.starred) 1 else 0)
                    put(Contacts.CUSTOM_RINGTONE, d.ringtone)
                    put(Contacts.SEND_TO_VOICEMAIL, if (d.sendToVoicemail) 1 else 0)
                },
                null, null,
            )
        }
    }

    /**
     * Przeniesienie do innego konta: nowy surowy kontakt w docelowym koncie z danymi formularza
     * (i dotychczasowym zdjęciem), potem usunięcie starego. Pozostałe surowe kontakty (np. WhatsApp)
     * zostają połączone z nowym.
     */
    private fun move(d: ContactDraft): Long? {
        val oldRaw = checkNotNull(d.rawContactId)
        val others = d.id?.let { id -> rawContacts(id).map { it.id }.filter { it != oldRaw } }.orEmpty()
        val photo = if (d.photoChanged) d.photo else photoBytes(oldRaw)
        val extra = hiddenRows(d.keepRows)
        val (newRaw, contactId) = write(
            d.copy(
                original = null, id = null, rawContactId = null, originalAccount = d.account,
                originalGroups = emptySet(), photo = photo, photoChanged = photo != null,
            ),
        )
        checkNotNull(newRaw) { "Nie zapisano kontaktu w nowym koncie" }
        try {
            // Wiersze niewidoczne w formularzu (np. druga notatka) też przechodzą do nowego konta.
            extra.forEach { row -> checkNotNull(cr.insert(Data.CONTENT_URI, row.apply { put(Data.RAW_CONTACT_ID, newRaw) })) }
            check(cr.delete(ContentUris.withAppendedId(RawContacts.CONTENT_URI, oldRaw), null, null) > 0) { "Nie usunięto starego wpisu" }
        } catch (e: Exception) {
            // Nieudane przeniesienie nie zostawia dwóch kopii.
            runCatching { cr.delete(ContentUris.withAppendedId(RawContacts.CONTENT_URI, newRaw), null, null) }
            throw e
        }
        if (others.isNotEmpty()) {
            val ops = ArrayList<ContentProviderOperation>()
            others.forEach { other ->
                ops.add(
                    ContentProviderOperation.newUpdate(ContactsContract.AggregationExceptions.CONTENT_URI)
                        .withValue(ContactsContract.AggregationExceptions.TYPE, ContactsContract.AggregationExceptions.TYPE_KEEP_TOGETHER)
                        .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID1, newRaw)
                        .withValue(ContactsContract.AggregationExceptions.RAW_CONTACT_ID2, other)
                        .build(),
                )
            }
            runCatching { cr.applyBatch(ContactsContract.AUTHORITY, ops) }
        }
        // Po połączeniu kontakt mógł dostać nowe id.
        val id = contactOfRaw(newRaw) ?: contactId
        if (id != null) applyOptions(id, d)
        repo.clearCache()
        return id
    }

    /** Treść wierszy tabeli Data (typ i kolumny DATA1–DATA14) do przepisania w innym surowym kontakcie. */
    private fun hiddenRows(ids: Set<Long>): List<ContentValues> {
        if (ids.isEmpty()) return emptyList()
        val columns = arrayOf(Data.MIMETYPE) + (1..14).map { "data$it" }
        return cr.query(Data.CONTENT_URI, columns, "${Data._ID} IN (${ids.joinToString(",")})", null, null)?.use { c ->
            buildList {
                while (c.moveToNext()) add(ContentValues().apply { columns.forEachIndexed { i, name -> c.getString(i)?.let { put(name, it) } } })
            }
        }.orEmpty()
    }

    private fun contactOfRaw(rawId: Long): Long? =
        cr.query(RawContacts.CONTENT_URI, arrayOf(RawContacts.CONTACT_ID), "${RawContacts._ID}=?", arrayOf(rawId.toString()), null)
            ?.use { c -> if (c.moveToFirst()) c.getLong(0).takeIf { it > 0 } else null }

    /** Pełne zdjęcie surowego kontaktu (DisplayPhoto), a gdy go nie ma – miniatura z tabeli Data. */
    private fun photoBytes(rawId: Long): ByteArray? = runCatching {
        val display = Uri.withAppendedPath(ContentUris.withAppendedId(RawContacts.CONTENT_URI, rawId), RawContacts.DisplayPhoto.CONTENT_DIRECTORY)
        runCatching { cr.openAssetFileDescriptor(display, "r")?.use { it.createInputStream().readBytes() } }.getOrNull()
            ?: cr.query(Data.CONTENT_URI, arrayOf(Photo.PHOTO), "${Data.RAW_CONTACT_ID}=? AND ${Data.MIMETYPE}=?", arrayOf(rawId.toString(), Photo.CONTENT_ITEM_TYPE), null)
                ?.use { c -> if (c.moveToFirst()) c.getBlob(0) else null }
    }.getOrNull()

    /** Zapis pól formularza do surowego kontaktu (nowego albo istniejącego). Zwraca (surowy kontakt, kontakt). */
    private fun write(d: ContactDraft): Pair<Long?, Long?> {
        val ops = ArrayList<ContentProviderOperation>()
        val rawId = d.rawContactId
        val parts = if (rawId == null) ContactPart.entries.toSet() else d.changedParts()
        fun dataInsert(): ContentProviderOperation.Builder = if (rawId == null) {
            ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, 0)
        } else {
            ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.RAW_CONTACT_ID, rawId)
        }
        fun ContentProviderOperation.Builder.primary(on: Boolean) = if (on) withValue(Data.IS_PRIMARY, 1).withValue(Data.IS_SUPER_PRIMARY, 1) else this
        fun String.orNull() = trim().ifEmpty { null }
        fun labelOf(f: DraftField) = if (f.type == ContactKinds.CUSTOM) f.label?.orNull() else null

        if (rawId == null) {
            ops.add(
                ContentProviderOperation.newInsert(RawContacts.CONTENT_URI)
                    .withValue(RawContacts.ACCOUNT_TYPE, d.account?.type)
                    .withValue(RawContacts.ACCOUNT_NAME, d.account?.name)
                    .build(),
            )
        } else {
            val replaced = parts.map(::mimeOf) + (if (d.photoChanged) listOf(Photo.CONTENT_ITEM_TYPE) else emptyList())
            if (replaced.isNotEmpty()) {
                val keep = if (d.keepRows.isEmpty()) "" else " AND ${Data._ID} NOT IN (${d.keepRows.joinToString(",")})"
                ops.add(
                    ContentProviderOperation.newDelete(Data.CONTENT_URI)
                        .withSelection(
                            "${Data.RAW_CONTACT_ID}=? AND ${Data.MIMETYPE} IN (${replaced.joinToString(",") { "?" }})$keep",
                            arrayOf(rawId.toString()) + replaced,
                        ).build(),
                )
            }
            val removedGroups = d.originalGroups - d.groups
            if (removedGroups.isNotEmpty()) {
                ops.add(
                    ContentProviderOperation.newDelete(Data.CONTENT_URI)
                        .withSelection(
                            "${Data.RAW_CONTACT_ID}=? AND ${Data.MIMETYPE}=? AND ${GroupMembership.GROUP_ROW_ID} IN (${removedGroups.joinToString(",")})",
                            arrayOf(rawId.toString(), GroupMembership.CONTENT_ITEM_TYPE),
                        ).build(),
                )
            }
        }
        if (ContactPart.NAME in parts) ops.add(
            dataInsert()
                .withValue(Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE)
                .withValue(StructuredName.GIVEN_NAME, d.given.orNull())
                .withValue(StructuredName.FAMILY_NAME, d.family.orNull())
                .withValue(StructuredName.MIDDLE_NAME, d.middle.orNull())
                .withValue(StructuredName.PREFIX, d.prefix.orNull())
                .withValue(StructuredName.SUFFIX, d.suffix.orNull())
                .withValue(StructuredName.PHONETIC_GIVEN_NAME, d.phoneticGiven.orNull())
                .withValue(StructuredName.PHONETIC_MIDDLE_NAME, d.phoneticMiddle.orNull())
                .withValue(StructuredName.PHONETIC_FAMILY_NAME, d.phoneticFamily.orNull())
                .build(),
        )
        if (ContactPart.PHONE in parts) d.phones.filter { it.value.isNotBlank() }.forEach {
            ops.add(
                dataInsert().withValue(Data.MIMETYPE, Phone.CONTENT_ITEM_TYPE).withValue(Phone.NUMBER, it.value.trim())
                    .withValue(Phone.TYPE, it.type).withValue(Phone.LABEL, labelOf(it)).primary(it.primary).build(),
            )
        }
        if (ContactPart.EMAIL in parts) d.emails.filter { it.value.isNotBlank() }.forEach {
            ops.add(
                dataInsert().withValue(Data.MIMETYPE, Email.CONTENT_ITEM_TYPE).withValue(Email.ADDRESS, it.value.trim())
                    .withValue(Email.TYPE, it.type).withValue(Email.LABEL, labelOf(it)).primary(it.primary).build(),
            )
        }
        if (ContactPart.ADDRESS in parts) d.addresses.filter { !it.isBlank }.forEach {
            ops.add(
                dataInsert().withValue(Data.MIMETYPE, StructuredPostal.CONTENT_ITEM_TYPE)
                    .withValue(StructuredPostal.FORMATTED_ADDRESS, it.formatted)
                    .withValue(StructuredPostal.STREET, it.street.orNull())
                    .withValue(StructuredPostal.POBOX, it.pobox.orNull())
                    .withValue(StructuredPostal.POSTCODE, it.postcode.orNull())
                    .withValue(StructuredPostal.CITY, it.city.orNull())
                    .withValue(StructuredPostal.REGION, it.region.orNull())
                    .withValue(StructuredPostal.COUNTRY, it.country.orNull())
                    .withValue(StructuredPostal.TYPE, it.type)
                    .withValue(StructuredPostal.LABEL, if (it.type == ContactKinds.CUSTOM) it.label?.orNull() else null)
                    .build(),
            )
        }
        if (ContactPart.WEBSITE in parts) d.websites.filter { it.value.isNotBlank() }.forEach {
            ops.add(dataInsert().withValue(Data.MIMETYPE, Website.CONTENT_ITEM_TYPE).withValue(Website.URL, it.value.trim()).withValue(Website.TYPE, it.type).withValue(Website.LABEL, labelOf(it)).build())
        }
        if (ContactPart.WORK in parts && listOf(d.organization, d.title, d.department, d.jobDescription).any { it.isNotBlank() }) {
            ops.add(
                dataInsert().withValue(Data.MIMETYPE, Organization.CONTENT_ITEM_TYPE)
                    .withValue(Organization.COMPANY, d.organization.orNull())
                    .withValue(Organization.TITLE, d.title.orNull())
                    .withValue(Organization.DEPARTMENT, d.department.orNull())
                    .withValue(Organization.JOB_DESCRIPTION, d.jobDescription.orNull())
                    .build(),
            )
        }
        if (ContactPart.NICKNAME in parts && d.nickname.isNotBlank()) ops.add(dataInsert().withValue(Data.MIMETYPE, Nickname.CONTENT_ITEM_TYPE).withValue(Nickname.NAME, d.nickname.trim()).build())
        if (ContactPart.NOTE in parts && d.note.isNotBlank()) ops.add(dataInsert().withValue(Data.MIMETYPE, Note.CONTENT_ITEM_TYPE).withValue(Note.NOTE, d.note.trim()).build())
        if (ContactPart.EVENT in parts && d.birthday.isNotBlank()) {
            ops.add(dataInsert().withValue(Data.MIMETYPE, Event.CONTENT_ITEM_TYPE).withValue(Event.START_DATE, d.birthday.trim()).withValue(Event.TYPE, Event.TYPE_BIRTHDAY).build())
        }
        if (ContactPart.EVENT in parts) d.events.filter { it.value.isNotBlank() }.forEach {
            ops.add(dataInsert().withValue(Data.MIMETYPE, Event.CONTENT_ITEM_TYPE).withValue(Event.START_DATE, it.value.trim()).withValue(Event.TYPE, it.type).withValue(Event.LABEL, labelOf(it)).build())
        }
        if (ContactPart.RELATION in parts) d.relations.filter { it.value.isNotBlank() }.forEach {
            ops.add(dataInsert().withValue(Data.MIMETYPE, Relation.CONTENT_ITEM_TYPE).withValue(Relation.NAME, it.value.trim()).withValue(Relation.TYPE, it.type).withValue(Relation.LABEL, labelOf(it)).build())
        }
        if (ContactPart.IM in parts) d.ims.filter { it.value.isNotBlank() }.forEach {
            ops.add(
                dataInsert().withValue(Data.MIMETYPE, Im.CONTENT_ITEM_TYPE).withValue(Im.DATA, it.value.trim())
                    .withValue(Im.TYPE, Im.TYPE_OTHER)
                    .withValue(Im.PROTOCOL, it.type)
                    .withValue(Im.CUSTOM_PROTOCOL, if (it.type == ContactKinds.IM_CUSTOM) it.label?.orNull() else null)
                    .build(),
            )
        }
        if (ContactPart.SIP in parts) d.sip.filter { it.value.isNotBlank() }.forEach {
            ops.add(dataInsert().withValue(Data.MIMETYPE, SipAddress.CONTENT_ITEM_TYPE).withValue(SipAddress.SIP_ADDRESS, it.value.trim().removePrefix("sip:")).withValue(SipAddress.TYPE, it.type).withValue(SipAddress.LABEL, labelOf(it)).build())
        }
        (d.groups - d.originalGroups).forEach {
            ops.add(dataInsert().withValue(Data.MIMETYPE, GroupMembership.CONTENT_ITEM_TYPE).withValue(GroupMembership.GROUP_ROW_ID, it).build())
        }
        if (d.photoChanged && d.photo != null) {
            ops.add(dataInsert().withValue(Data.MIMETYPE, Photo.CONTENT_ITEM_TYPE).withValue(Photo.PHOTO, d.photo).withValue(Data.IS_SUPER_PRIMARY, 1).build())
        }
        if (ops.isEmpty()) return rawId to d.id
        val res = cr.applyBatch(ContactsContract.AUTHORITY, ops)
        if (rawId != null) return rawId to d.id
        val newRaw = res.firstOrNull()?.uri?.let { ContentUris.parseId(it) } ?: return null to null
        return newRaw to contactOfRaw(newRaw)
    }
}
