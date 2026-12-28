package com.blacksingularities.opencall.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Notatka do rozmowy: przypisana do numeru, więc działa też dla osób spoza kontaktów. */
data class CallNote(val id: Long, val number: String, val text: String, val at: Long)

/** Notatki do rozmów w pamięci aplikacji (nie w kontaktach – te synchronizują się z kontem). */
class CallNotes(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("opendial_notes", Context.MODE_PRIVATE)

    fun load(): List<CallNote> = decode(prefs.getString(KEY, null))

    /** Zmiana pod blokadą: notatkę może dodać ekran rozmowy i lista jednocześnie. */
    fun update(t: (List<CallNote>) -> List<CallNote>): List<CallNote> = synchronized(LOCK) {
        t(load()).sortedByDescending { it.at }.also { prefs.edit().putString(KEY, encode(it).toString()).apply() }
    }

    fun add(number: String, text: String, at: Long = System.currentTimeMillis()): List<CallNote> = update { list ->
        list + CallNote((list.maxOfOrNull { it.id } ?: 0L) + 1, number, text.trim(), at)
    }

    companion object {
        private const val KEY = "notes"
        private val LOCK = Any()

        fun encode(list: List<CallNote>): JSONArray = JSONArray(
            list.map { JSONObject().put("id", it.id).put("number", it.number).put("text", it.text).put("at", it.at) },
        )

        fun decode(raw: String?): List<CallNote> = runCatching {
            val a = JSONArray(raw ?: "[]")
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                CallNote(o.optLong("id"), o.optString("number"), o.optString("text"), o.optLong("at")).takeIf { it.text.isNotBlank() && it.number.isNotBlank() }
            }
        }.getOrDefault(emptyList())

        /** Łączy notatki z kopii z obecnymi: te same (numer, treść, czas) nie są dublowane. */
        fun merge(current: List<CallNote>, restored: List<CallNote>): List<CallNote> {
            var next = (current.maxOfOrNull { it.id } ?: 0L) + 1
            val known = current.map { Triple(it.number, it.text, it.at) }.toHashSet()
            return current + restored.filter { known.add(Triple(it.number, it.text, it.at)) }.map { it.copy(id = next++) }
        }
    }
}
