package com.blacksingularities.opencall.launcher

import android.Manifest
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract
import com.blacksingularities.opencall.data.ContactsRepo
import com.blacksingularities.opencall.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Skróty i widżet ulubionych bez otwierania aplikacji: system uruchamia zadanie po zmianie w kontaktach.
 * Takie zadanie jest jednorazowe, więc po każdym uruchomieniu zgłaszamy je ponownie.
 */
class LauncherSyncJob : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters): Boolean {
        scope.launch {
            runCatching {
                if (checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
                    val order = SettingsStore(this@LauncherSyncJob).load().nameOrder
                    Launcher.update(this@LauncherSyncJob, ContactsRepo(this@LauncherSyncJob).loadAll(order, starredOnly = true))
                }
            }
            jobFinished(params, false)
            schedule(this@LauncherSyncJob, again = true)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val JOB_ID = 7044

        fun schedule(context: Context, again: Boolean = false) {
            val js = context.getSystemService(JobScheduler::class.java) ?: return
            if (!again && js.getPendingJob(JOB_ID) != null) return
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, LauncherSyncJob::class.java))
                .addTriggerContentUri(JobInfo.TriggerContentUri(ContactsContract.Contacts.CONTENT_URI, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
                .setTriggerContentUpdateDelay(5_000)
                .setTriggerContentMaxDelay(60_000)
                .build()
            runCatching { js.schedule(job) }
        }
    }
}
