package com.blacksingularities.opencall.data

import com.blacksingularities.opencall.i18n.tr

/** Kontakt na liście: dane potrzebne do wyświetlenia, wyszukiwania i wybierania T9. */
data class Contact(
    val id: Long,
    val lookupKey: String,
    val name: String,
    val photoUri: String?,
    val starred: Boolean,
    val numbers: List<PhoneNumber>,
    /** Nazwa w postaci cyfr klawiatury (T9) – liczona raz przy wczytaniu. */
    val t9: String = PhoneText.toT9(name),
    /** Nazwa bez polskich znaków, małymi literami – do wyszukiwania. */
    val searchName: String = PhoneText.fold(name),
) {
    val primaryNumber: PhoneNumber? get() = numbers.firstOrNull { it.primary } ?: numbers.firstOrNull()
}

data class PhoneNumber(
    val number: String,
    val type: Int,
    val label: String?,
    val primary: Boolean = false,
    val normalized: String = PhoneText.digits(number),
)

/** Rodzaj połączenia w rejestrze – odpowiada stałym CallLog.Calls.*_TYPE. */
enum class CallKind { INCOMING, OUTGOING, MISSED, REJECTED, BLOCKED, VOICEMAIL;

    companion object {
        fun of(type: Int): CallKind = when (type) {
            1 -> INCOMING
            2 -> OUTGOING
            3 -> MISSED
            4 -> VOICEMAIL
            5 -> REJECTED
            6 -> BLOCKED
            7 -> INCOMING // ANSWERED_EXTERNALLY
            else -> INCOMING
        }
    }
}

/** Jeden wpis rejestru połączeń. */
data class CallEntry(
    val id: Long,
    val number: String,
    val name: String?,
    val photoUri: String?,
    val kind: CallKind,
    val date: Long,
    val durationSec: Long,
    val accountId: String?,
    val location: String?,
    /** Numer ukryty / zastrzeżony / płatny (NUMBER_PRESENTATION ≠ ALLOWED). */
    val hidden: Boolean,
    val isNew: Boolean,
    val video: Boolean,
    /** Nagranie poczty głosowej (content://…) – gdy operator i system je pobrały. */
    val voicemailUri: String? = null,
)

/** Kolejne połączenia z tym samym numerem tego samego dnia – jeden wiersz na liście „Ostatnie”. */
data class CallGroup(
    val entries: List<CallEntry>,
) {
    val first: CallEntry get() = entries.first()
    val key: String get() = "${first.id}"
    val count: Int get() = entries.size
    val missed: Boolean get() = first.kind == CallKind.MISSED || first.kind == CallKind.REJECTED
    val unseenMissed: Boolean get() = entries.any { it.kind == CallKind.MISSED && it.isNew }
}

/** Szczegóły kontaktu odczytane z tabeli Data. */
data class ContactDetails(
    val id: Long,
    val lookupKey: String,
    val name: String,
    val photoUri: String?,
    val starred: Boolean,
    val phones: List<PhoneNumber>,
    val emails: List<LabeledValue>,
    val addresses: List<LabeledValue>,
    val websites: List<LabeledValue>,
    val organization: String?,
    val title: String?,
    val nickname: String?,
    val note: String?,
    val birthday: String?,
    val events: List<LabeledValue>,
    val rawContactIds: List<Long>,
    val accounts: List<String>,
    val customRingtone: String?,
    val sendToVoicemail: Boolean,
    val department: String? = null,
    val jobDescription: String? = null,
    val phoneticName: String? = null,
    val relations: List<LabeledValue> = emptyList(),
    /** Komunikatory: value = identyfikator, type = protokół (Im.PROTOCOL_*), label = nazwa własnego protokołu. */
    val ims: List<LabeledValue> = emptyList(),
    val sip: List<LabeledValue> = emptyList(),
    val groups: List<String> = emptyList(),
    /** Konta surowych kontaktów – do plakietek w nagłówku. */
    val accountRefs: List<AccountRef> = emptyList(),
)

data class LabeledValue(val value: String, val type: Int, val label: String?, val primary: Boolean = false)

/** Adres w polach (StructuredPostal). */
data class PostalField(
    val street: String = "",
    val postcode: String = "",
    val city: String = "",
    val region: String = "",
    val country: String = "",
    val type: Int = 1,
    val label: String? = null,
    /** Skrytka pocztowa – osobna kolumna systemu, nie część ulicy. */
    val pobox: String = "",
) {
    /** Zapis w jednej linii (do mapy i listy): „ul. Długa 1, 00-001 Warszawa, Polska”. */
    val formatted: String
        get() = listOf(
            street.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", "),
            if (pobox.isBlank()) "" else tr("skr. poczt. {0}", pobox.trim()),
            listOf(postcode.trim(), city.trim()).filter { it.isNotEmpty() }.joinToString(" "),
            region.trim(),
            country.trim(),
        ).filter { it.isNotEmpty() }.joinToString(", ")

    val isBlank: Boolean get() = formatted.isBlank()
}

/** Grupa (etykieta) kontaktów w koncie. */
data class GroupRef(val id: Long, val title: String)

/** Surowy kontakt składający się na widok kontaktu – do listy „Połączone kontakty”. */
data class RawRef(val id: Long, val account: AccountRef, val name: String)

/** Dane formularza edycji kontaktu. */
data class ContactDraft(
    val id: Long? = null,
    val rawContactId: Long? = null,
    val prefix: String = "",
    val given: String = "",
    val middle: String = "",
    val family: String = "",
    val suffix: String = "",
    val phoneticGiven: String = "",
    val phoneticMiddle: String = "",
    val phoneticFamily: String = "",
    val nickname: String = "",
    val organization: String = "",
    val title: String = "",
    val department: String = "",
    val jobDescription: String = "",
    val phones: List<DraftField> = listOf(DraftField("", 2)),
    val emails: List<DraftField> = emptyList(),
    val addresses: List<PostalField> = emptyList(),
    val websites: List<DraftField> = emptyList(),
    val birthday: String = "",
    /** Wydarzenia poza urodzinami: value = data (RRRR-MM-DD albo --MM-DD), type = Event.TYPE_*. */
    val events: List<DraftField> = emptyList(),
    /** Relacje: value = imię i nazwisko osoby, type = Relation.TYPE_*. */
    val relations: List<DraftField> = emptyList(),
    /** Komunikatory: value = identyfikator, type = Im.PROTOCOL_*, label = nazwa własnego protokołu. */
    val ims: List<DraftField> = emptyList(),
    val sip: List<DraftField> = emptyList(),
    val note: String = "",
    val photo: ByteArray? = null,
    val photoChanged: Boolean = false,
    val account: AccountRef? = null,
    /** Konto, w którym kontakt był przy otwarciu formularza – zmiana oznacza przeniesienie. */
    val originalAccount: AccountRef? = null,
    /** Zaznaczone grupy (Groups._ID) i te, które były przy otwarciu formularza. */
    val groups: Set<Long> = emptySet(),
    val originalGroups: Set<Long> = emptySet(),
    /** Nazwy grup w kopii i imporcie (identyfikatory są inne na każdym telefonie). */
    val groupNames: List<String> = emptyList(),
    val starred: Boolean = false,
    val ringtone: String? = null,
    val sendToVoicemail: Boolean = false,
    /** Edytowany kontakt z karty SIM: jego dotychczasowa nazwa i numer (do odszukania rekordu). */
    val simOriginal: Pair<String, String>? = null,
    /** Stan przy otwarciu formularza: przy zapisie zmieniają się tylko te części, które naprawdę edytowano. */
    val original: ContactDraft? = null,
    /** Wiersze (Data._ID), których formularz nie pokazuje – np. druga notatka; zapis ich nie usuwa. */
    val keepRows: Set<Long> = emptySet(),
    /** Ile innych wpisów (np. z drugiego konta) jest połączonych w ten sam kontakt. */
    val linkedCount: Int = 0,
) {
    /** Części kontaktu różniące się od stanu przy otwarciu; dla nowego kontaktu – wszystkie. */
    fun changedParts(): Set<ContactPart> {
        val o = original ?: return ContactPart.entries.toSet()
        return ContactPart.entries.filter { it.of(this) != it.of(o) }.toSet()
    }


    val displayName: String
        get() = listOf(prefix, given, middle, family, suffix).filter { it.isNotBlank() }.joinToString(" ").trim()

    val phoneticName: String
        get() = listOf(phoneticGiven, phoneticMiddle, phoneticFamily).filter { it.isNotBlank() }.joinToString(" ").trim()

    val isEmpty: Boolean
        get() = displayName.isBlank() && organization.isBlank() && phones.all { it.value.isBlank() } && emails.all { it.value.isBlank() }

    /** Kontakt zmienia konto (np. z pamięci telefonu do Google). */
    val moving: Boolean
        get() = id != null && simOriginal == null && account?.sim != true && account != originalAccount

    // ByteArray porównuje się po referencji – formularz traktuje zmianę zdjęcia przez [photoChanged].
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ContactDraft) return false
        return toList() == other.toList() && (photo === other.photo || photo.contentEquals(other.photo))
    }

    private fun toList(): List<Any?> = listOf(
        id, rawContactId, prefix, given, middle, family, suffix, phoneticGiven, phoneticMiddle, phoneticFamily, nickname,
        organization, title, department, jobDescription, phones, emails, addresses, websites, birthday, events, relations,
        ims, sip, note, photoChanged, account, originalAccount, groups, originalGroups, groupNames, starred, ringtone, sendToVoicemail, simOriginal,
    )

    override fun hashCode(): Int = toList().hashCode()
}

/** Część kontaktu zapisywana osobno (jeden typ danych w ContactsContract). */
enum class ContactPart(val of: (ContactDraft) -> Any?) {
    NAME({ listOf(it.prefix, it.given, it.middle, it.family, it.suffix, it.phoneticGiven, it.phoneticMiddle, it.phoneticFamily) }),
    PHONE({ it.phones }),
    EMAIL({ it.emails }),
    ADDRESS({ it.addresses }),
    WEBSITE({ it.websites }),
    WORK({ listOf(it.organization, it.title, it.department, it.jobDescription) }),
    NICKNAME({ it.nickname }),
    NOTE({ it.note }),
    EVENT({ listOf(it.birthday, it.events) }),
    RELATION({ it.relations }),
    IM({ it.ims }),
    SIP({ it.sip }),
}

/** Konta komunikatorów, które nie przyjmują zmian z zewnątrz. */
fun readOnlyAccount(type: String?): Boolean = type != null && listOf("whatsapp", "telegram", "signal").any { it in type }

/** Łączy dane połączonych wpisów w jeden kontakt: pierwsza niepusta nazwa i firma, listy bez powtórzeń. */
fun mergeDrafts(list: List<ContactDraft>): ContactDraft? {
    if (list.size < 2) return list.firstOrNull()
    val name = list.firstOrNull { it.displayName.isNotBlank() } ?: list.first()
    val work = list.firstOrNull { d -> listOf(d.organization, d.title, d.department, d.jobDescription).any { it.isNotBlank() } } ?: name
    fun fields(get: (ContactDraft) -> List<DraftField>, same: (String, String) -> Boolean = { a, b -> a.trim().equals(b.trim(), ignoreCase = true) }): List<DraftField> {
        val out = ArrayList<DraftField>()
        list.flatMap(get).filter { it.value.isNotBlank() }.forEach { f -> if (out.none { it.type == f.type && it.label == f.label && same(it.value, f.value) }) out.add(f) }
        return out
    }
    fun contactPoints(get: (ContactDraft) -> List<DraftField>, same: (String, String) -> Boolean) =
        list.flatMap(get).filter { it.value.isNotBlank() }.fold(emptyList<DraftField>()) { out, f -> if (out.any { same(it.value, f.value) }) out else out + f }
    return name.copy(
        nickname = list.firstNotNullOfOrNull { it.nickname.ifBlank { null } }.orEmpty(),
        organization = work.organization,
        title = work.title,
        department = work.department,
        jobDescription = work.jobDescription,
        phones = contactPoints({ it.phones }, PhoneText::sameNumber).ifEmpty { name.phones },
        emails = contactPoints({ it.emails }) { a, b -> a.trim().equals(b.trim(), ignoreCase = true) },
        addresses = list.flatMap { it.addresses }.filter { !it.isBlank }.distinctBy { it.formatted.lowercase() },
        websites = fields({ it.websites }),
        birthday = list.firstNotNullOfOrNull { it.birthday.ifBlank { null } }.orEmpty(),
        events = fields({ it.events }),
        relations = fields({ it.relations }),
        ims = fields({ it.ims }),
        sip = fields({ it.sip }),
        note = list.map { it.note.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("\n"),
    )
}

data class DraftField(val value: String, val type: Int, val label: String? = null, val primary: Boolean = false)

/** Konto, do którego trafia nowy kontakt (null = pamięć telefonu). */
data class AccountRef(
    val type: String?,
    val name: String?,
    /** Karta SIM (identyfikator subskrypcji) – zapis idzie wtedy przez [SimRepo], nie przez konto. */
    val simSubId: Int? = null,
    /** Numer gniazda karty (0, 1) – do etykiety „SIM 1”. */
    val simSlot: Int = 0,
) {
    val local: Boolean get() = simSubId == null && (type == null || name == null)
    val sim: Boolean get() = simSubId != null
}

/** Karta SIM / konto telefoniczne do wybierania numeru. */
data class SimAccount(val id: String, val label: String, val number: String?, val slot: Int, val color: Int)

/** Zapamiętana karta tylko wtedy, gdy nadal jest w telefonie; przed wczytaniem listy kart ([ids] puste) – bez zmian. */
fun usableSim(id: String?, ids: List<String>): String? = id?.takeIf { ids.isEmpty() || it in ids }

/** Para kontaktów prawdopodobnie zdublowanych. */
data class DuplicateGroup(val reason: String, val contacts: List<Contact>)

/** Statystyki połączeń z wybranego okresu. */
data class CallStats(
    val total: Int,
    val incoming: Int,
    val outgoing: Int,
    val missed: Int,
    val talkSec: Long,
    val inSec: Long,
    val outSec: Long,
    val longest: CallEntry?,
    val top: List<Pair<String, Int>>,
    val topTime: List<Pair<String, Long>>,
    val byWeekday: IntArray,
    val byHour: IntArray,
)
