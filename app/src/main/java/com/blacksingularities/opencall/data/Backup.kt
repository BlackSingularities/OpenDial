package com.blacksingularities.opencall.data

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.blacksingularities.opencall.BuildConfig
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** Część kopii poza kontaktami: ustawienia z regułami blokad, zablokowane numery i notatki. */
data class BackupData(val settings: AppSettings, val blocked: List<String>, val notes: List<CallNote>) {
    fun encode(): JSONObject = JSONObject()
        .put("format", FORMAT)
        .put("settings", SettingsStore.encode(settings))
        .put("blocked", JSONArray(blocked))
        .put("notes", CallNotes.encode(notes))

    companion object {
        const val FORMAT = 1

        fun decode(o: JSONObject): BackupData {
            val numbers = o.optJSONArray("blocked") ?: JSONArray()
            return BackupData(
                SettingsStore.decode(o.optJSONObject("settings") ?: JSONObject()),
                (0 until numbers.length()).map { numbers.optString(it) }.filter { it.isNotBlank() },
                CallNotes.decode(o.optJSONArray("notes")?.toString()),
            )
        }
    }
}

/**
 * Ustawienia z kopii bez tego, co należy do konkretnego telefonu: kart SIM, przekierowania u operatora
 * i folderu kopii. Te zostają takie, jakie są w [current].
 */
fun AppSettings.restoredOnto(current: AppSettings): AppSettings = copy(
    defaultSim = current.defaultSim,
    contactSim = current.contactSim,
    backupFolder = current.backupFolder,
    onboardingDone = current.onboardingDone,
    ai = ai.copy(forwardingOn = current.ai.forwardingOn, forwardedNumber = current.ai.forwardedNumber),
)

/**
 * Kopia zapasowa: plik .vcf z kontaktami albo pełny .zip (kontakty ze zdjęciami i grupami, ustawienia,
 * reguły blokad, zablokowane numery, notatki). Klucze API i rozmowy asystenta do kopii nie wchodzą.
 */
class Backup(private val context: Context) {
    data class Export(val saved: Int, val failed: Int)
    data class Restored(val contacts: ImportResult, val settings: AppSettings, val notes: List<CallNote>, val blockedFailed: Int)

    private val contacts = ContactsRepo(context)
    private val blocks = BlockRepo(context)

    /** Kontakty zapisywane po kolei, żeby zdjęcia nie zajęły całej pamięci. */
    fun writeContacts(out: OutputStream): Export {
        val w = out.writer(Charsets.UTF_8).buffered()
        var saved = 0
        var failed = 0
        contacts.contactIds().forEach { id ->
            val card = runCatching { contacts.fullDraft(id)?.takeIf { !it.isEmpty }?.let { VCard.write(it, backup = true) } }
            card.onFailure { failed++ }
            card.getOrNull()?.let {
                w.write(it)
                saved++
            }
        }
        w.flush()
        return Export(saved, failed)
    }

    fun writeAll(out: OutputStream): Export {
        val zip = ZipOutputStream(out.buffered())
        zip.putNextEntry(ZipEntry(DATA))
        val data = BackupData(SettingsStore(context).load(), blocks.list(), CallNotes(context).load())
        zip.write(data.encode().put("app", BuildConfig.VERSION_NAME).put("created", System.currentTimeMillis()).toString(1).toByteArray())
        zip.closeEntry()
        zip.putNextEntry(ZipEntry(CONTACTS))
        val result = writeContacts(zip)
        zip.closeEntry()
        zip.finish()
        zip.flush()
        return result
    }

    /** Plik .vcf w dowolnym kodowaniu: pierwszy przebieg je rozpoznaje, drugi czyta kontakty. */
    fun importContacts(uri: Uri): ImportResult {
        val charset = open(uri).use { TextCharset.detect(it) }
        return open(uri).use { importContacts(it.reader(charset)) }
    }

    /** Dodaje kontakty, których jeszcze nie ma; błędny wpis nie przerywa importu. */
    private fun importContacts(input: java.io.Reader): ImportResult {
        val accounts = contacts.accounts()
        val account = accounts.firstOrNull { !it.local && !it.sim } ?: accounts.firstOrNull { !it.sim }
        val index = contacts.importIndex()
        val groups = HashMap<String, Long>()
        var added = 0
        var skipped = 0
        var failed = 0
        VCard.parse(input) { d ->
            if (index.contains(d)) {
                skipped++
            } else {
                runCatching { contacts.saveImported(d, account, groups) }
                    .onSuccess {
                        added++
                        index.add(d)
                    }
                    .onFailure { failed++ }
            }
        }
        return ImportResult(added, skipped, failed)
    }

    /** Odtwarza pełną kopię. Ustawienia zwraca wywołującemu – to on trzyma ich bieżący stan. */
    fun restore(uri: Uri): Restored {
        var data: BackupData? = null
        var result = ImportResult(0, 0, 0)
        ZipInputStream(open(uri).buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                when (entry.name) {
                    DATA -> data = BackupData.decode(JSONObject(zip.readBytes().toString(Charsets.UTF_8)))
                    // Dane są w pliku pierwsze – bez nich to nie jest kopia OpenDial.
                    CONTACTS -> if (data != null) result = importContacts(zip.reader(Charsets.UTF_8))
                }
            }
        }
        val d = checkNotNull(data) { "To nie jest kopia OpenDial" }
        val notes = CallNotes(context).update { CallNotes.merge(it, d.notes) }
        val failed = d.blocked.count { !blocks.block(it) }
        return Restored(result, d.settings, notes, failed)
    }

    private fun open(uri: Uri): InputStream = checkNotNull(context.contentResolver.openInputStream(uri)) { "Nie można otworzyć pliku" }

    companion object {
        private const val DATA = "opendial.json"
        private const val CONTACTS = "contacts.vcf"
    }
}

/** Cotygodniowa pełna kopia do folderu wybranego przez użytkownika; zostają [KEEP] ostatnie pliki. */
object AutoBackup {
    private const val JOB_ID = 7043
    private const val KEEP = 4
    private const val WEEK = 7 * 86_400_000L
    private val NAME = Regex("OpenDial-auto-\\d{4}-\\d{2}-\\d{2}-\\d{4}.*\\.zip")

    /** Wynik ostatniej próby: czas udanej kopii (0 – jeszcze żadnej) i czy ostatnia próba zawiodła. */
    data class Status(val last: Long, val failed: Boolean)

    private fun prefs(context: Context) = context.getSharedPreferences("opendial_backup", Context.MODE_PRIVATE)

    fun status(context: Context): Status = prefs(context).let { Status(it.getLong("last", 0L), it.getBoolean("failed", false)) }

    fun schedule(context: Context, s: AppSettings) {
        val js = context.getSystemService(JobScheduler::class.java) ?: return
        if (s.backupFolder.isBlank()) {
            js.cancel(JOB_ID)
            return
        }
        if (js.getPendingJob(JOB_ID) != null) return
        val job = JobInfo.Builder(JOB_ID, ComponentName(context, BackupJob::class.java))
            .setPeriodic(86_400_000L)
            .setRequiresBatteryNotLow(true)
            .setPersisted(true)
            .build()
        runCatching { js.schedule(job) }
    }

    /** Sprawdzenie raz dziennie; po nieudanej próbie następna już kolejnego dnia, a nie za tydzień. */
    fun runIfDue(context: Context) {
        if (SettingsStore(context).load().backupFolder.isBlank()) return
        // Zapas 12 godzin, bo system uruchamia zadanie o różnych porach.
        if (System.currentTimeMillis() - status(context).last < WEEK - WEEK / 14) return
        run(context)
    }

    /** Jedna kopia teraz; stare pliki znikają dopiero po udanym zapisie nowego. */
    @Synchronized
    fun run(context: Context): Boolean {
        val folder = SettingsStore(context).load().backupFolder
        if (folder.isBlank()) return false
        val ok = runCatching { write(context, Uri.parse(folder)) }.isSuccess
        prefs(context).edit().putBoolean("failed", !ok).apply { if (ok) putLong("last", System.currentTimeMillis()) }.apply()
        return ok
    }

    private fun write(context: Context, tree: Uri) {
        val cr = context.contentResolver
        val root = DocumentsContract.getTreeDocumentId(tree)
        val dir = DocumentsContract.buildDocumentUriUsingTree(tree, root)
        val stamp = SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.ROOT).format(Date())
        val doc = checkNotNull(DocumentsContract.createDocument(cr, dir, "application/zip", "OpenDial-auto-$stamp.zip"))
        try {
            checkNotNull(cr.openOutputStream(doc, "w")).use { Backup(context).writeAll(it) }
        } catch (e: Exception) {
            // Niedokończony plik wyglądałby jak dobra kopia.
            runCatching { DocumentsContract.deleteDocument(cr, doc) }
            throw e
        }
        runCatching {
            val files = ArrayList<Pair<String, String>>()
            cr.query(
                DocumentsContract.buildChildDocumentsUriUsingTree(tree, root),
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null,
            )?.use { c -> while (c.moveToNext()) files += c.getString(0).orEmpty() to c.getString(1) }
            files.filter { NAME.matches(it.first) }.sortedByDescending { it.first }.drop(KEEP).forEach { (_, id) ->
                DocumentsContract.deleteDocument(cr, DocumentsContract.buildDocumentUriUsingTree(tree, id))
            }
        }
    }
}

/** Zadanie okresowe automatycznej kopii. */
class BackupJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            runCatching { AutoBackup.runIfDue(this@BackupJob) }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}
