package com.blacksingularities.opencall.data

import java.io.BufferedInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Co jest już w telefonie: rozpoznaje kontakty z pliku, których nie trzeba dodawać drugi raz. */
class ImportIndex {
    private class Known(val phones: HashSet<String> = HashSet(), val emails: HashSet<String> = HashSet())

    private val byName = HashMap<String, Known>()

    /** Nazwa bez wielkości liter, znaków diakrytycznych, interpunkcji i kolejności słów. */
    private fun nameKey(name: String): String = if (name.none { it.isLetter() } && name.count { it.isDigit() } >= 3) {
        // Kontakt bez nazwy system pokazuje pod numerem – zapis numeru bywa różny.
        PhoneText.key(name)
    } else PhoneText.fold(name).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.sorted().joinToString(" ")

    private fun phoneKeys(list: List<String>) = list.map { PhoneText.key(it) }.filter { it.isNotEmpty() }
    private fun emailKeys(list: List<String>) = list.map { it.trim().lowercase() }.filter { it.isNotEmpty() }

    fun add(name: String, phones: List<String>, emails: List<String>) {
        val known = byName.getOrPut(nameKey(name)) { Known() }
        known.phones += phoneKeys(phones)
        known.emails += emailKeys(emails)
    }

    private fun nameOf(d: ContactDraft) = d.displayName
        .ifBlank { d.organization }
        .ifBlank { d.phones.firstOrNull { it.value.isNotBlank() }?.value.orEmpty() }
        .ifBlank { d.emails.firstOrNull { it.value.isNotBlank() }?.value.orEmpty() }

    fun add(d: ContactDraft) = add(nameOf(d), d.phones.map { it.value }, d.emails.map { it.value })

    /** Ta sama nazwa i wszystkie numery; bez numerów – wszystkie e-maile; sama nazwa, gdy nie ma nic więcej. */
    fun contains(d: ContactDraft): Boolean {
        val known = byName[nameKey(nameOf(d))] ?: return false
        val phones = phoneKeys(d.phones.map { it.value })
        if (phones.isNotEmpty()) return known.phones.containsAll(phones)
        return known.emails.containsAll(emailKeys(d.emails.map { it.value }))
    }
}

/** Wynik importu: dodane, pominięte (już są w telefonie) i odrzucone przez bazę kontaktów. */
data class ImportResult(val added: Int, val skipped: Int, val failed: Int)

/** Kodowanie pliku tekstowego: znacznik BOM, UTF-16 bez znacznika, poprawne UTF-8, a na końcu windows-1250. */
object TextCharset {
    fun detect(input: InputStream): Charset {
        val source = BufferedInputStream(input, BUFFER)
        source.mark(4)
        val head = ByteArray(4)
        var got = 0
        while (got < 4) {
            val n = source.read(head, got, 4 - got)
            if (n < 0) break
            got += n
        }
        source.reset()
        fun b(i: Int) = if (i < got) head[i].toInt() and 0xFF else -1
        return when {
            b(0) == 0xEF && b(1) == 0xBB && b(2) == 0xBF -> Charsets.UTF_8
            b(0) == 0xFF && b(1) == 0xFE -> Charsets.UTF_16LE
            b(0) == 0xFE && b(1) == 0xFF -> Charsets.UTF_16BE
            got == 4 && b(0) != 0 && b(1) == 0 && b(3) == 0 -> Charsets.UTF_16LE
            got == 4 && b(0) == 0 && b(1) != 0 && b(2) == 0 -> Charsets.UTF_16BE
            isUtf8(source) -> Charsets.UTF_8
            else -> runCatching { charset("windows-1250") }.getOrDefault(Charsets.ISO_8859_1)
        }
    }

    private const val BUFFER = 64 * 1024

    private fun isUtf8(input: InputStream): Boolean {
        val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
        val bytes = ByteBuffer.allocate(BUFFER)
        val chars = CharBuffer.allocate(BUFFER)
        while (true) {
            val n = input.read(bytes.array(), bytes.position(), bytes.remaining())
            if (n > 0) bytes.position(bytes.position() + n)
            bytes.flip()
            if (decoder.decode(bytes, chars, n < 0).isError) return false
            if (n < 0) return true
            // Znak rozcięty na granicy bufora zostaje na następny obrót.
            bytes.compact()
            chars.clear()
        }
    }
}
