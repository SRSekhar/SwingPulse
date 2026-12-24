package com.example.data.remote

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import com.example.data.local.PreferencesRepository
import com.example.security.ensureAppCheckProviderInstalled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val JOB_TAG = "AutoTelegramJob"
private const val JOB_ID_AUTONOMOUS_TELEGRAM = 9401
private const val PERIODIC_INTERVAL_MS = 15L * 60L * 1000L // Android minimum periodic interval (15 min)

/**
 * Zero-cost on-device background runner using Android JobScheduler.
 * Runs every ~15 min (survives app close & device reboot) without needing a PC.
 */
class AutonomousTelegramJobService : JobService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        activeJob?.cancel()
        activeJob = serviceScope.launch {
            var shouldReschedule = false
            try {
                // On cold background starts MainActivity.onCreate() has not run yet.
                ensureAppCheckProviderInstalled(applicationContext)
                val prefs = PreferencesRepository(applicationContext).preferencesFlow.first()
                val parts = mutableListOf<String>()
                var tgError: String? = null
                if (prefs.hasTelegramToken && prefs.autonomousBackgroundSync) {
                    val report = MultiAgentSignalDesk.syncTelegramAndRunAgents(
                        context = applicationContext,
                        useAi = true,
                        skipIfBusy = true,
                        runNseGenerators = false
                    )
                    tgError = report.lastError
                    if (!report.lastError.isNullOrBlank() && report.signalsCreated == 0) {
                        parts.add("TG: ${report.lastError.take(48)}")
                    } else if (report.signalsCreated > 0) {
                        parts.add("TG ${report.signalsCreated}")
                    }
                }
                if (prefs.autoGenerateSignals || prefs.autoGenerateFnoSignals) {
                    val nseReport = MultiAgentSignalDesk.runNseAutoGenerators(
                        context = applicationContext,
                        prefsOverride = prefs,
                        highConvictionOnly = true,
                        skipIfBusy = true
                    )
                    if (!nseReport.skippedBusy) {
                        parts.add("NSE ${nseReport.stocksCreated}S/${nseReport.fnoCreated}O")
                    }
                }
                val gradeReport = LiveSignalGrader.gradePendingSignals(applicationContext)
                val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                if (gradeReport.newlyGraded > 0) parts.add("${gradeReport.newlyGraded} graded")
                val status = "BG $timeStr • ${parts.joinToString(" • ").ifEmpty { "OK" }}"
                PreferencesRepository(applicationContext).setLastAutonomousSyncLabel(status)
                shouldReschedule = isTransientSyncError(tgError)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(JOB_TAG, "Background sweep failed: ${e.javaClass.simpleName}")
                val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                PreferencesRepository(applicationContext)
                    .setLastAutonomousSyncLabel("BG $timeStr • Retry (${e.javaClass.simpleName})")
                shouldReschedule = true
            } finally {
                jobFinished(params, shouldReschedule)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        activeJob?.cancel()
        return true
    }

    companion object {
        fun schedule(context: Context, wifiOnly: Boolean = true): Boolean {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return false
            val component = ComponentName(context, AutonomousTelegramJobService::class.java)
            val networkType = if (wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
            val info = JobInfo.Builder(JOB_ID_AUTONOMOUS_TELEGRAM, component)
                .setRequiredNetworkType(networkType)
                .setPeriodic(PERIODIC_INTERVAL_MS)
                .setPersisted(true)
                .build()
            val result = scheduler.schedule(info)
            return result == JobScheduler.RESULT_SUCCESS
        }

        fun shouldSchedule(prefs: com.example.data.local.AppPreferences): Boolean {
            return (prefs.autonomousBackgroundSync && prefs.hasTelegramToken) ||
                prefs.autoGenerateSignals ||
                prefs.autoGenerateFnoSignals
        }

        fun scheduleIfNeeded(context: Context, wifiOnly: Boolean = true): Boolean {
            if (isScheduled(context)) return true
            return schedule(context, wifiOnly = wifiOnly)
        }

        fun cancel(context: Context) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            scheduler.cancel(JOB_ID_AUTONOMOUS_TELEGRAM)
        }

        fun isScheduled(context: Context): Boolean {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return false
            return scheduler.allPendingJobs.any { it.id == JOB_ID_AUTONOMOUS_TELEGRAM }
        }

        fun isIgnoringBatteryOptimizations(context: Context): Boolean {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
            return pm.isIgnoringBatteryOptimizations(context.packageName)
        }

        private fun isTransientSyncError(error: String?): Boolean {
            if (error.isNullOrBlank()) return false
            val low = error.lowercase()
            return "timed out" in low ||
                "network error" in low ||
                "cannot resolve" in low ||
                "connection refused" in low ||
                "http 429" in low ||
                "http 5" in low
        }
    }
}

/** Re-registers the background Telegram job after device reboot or app updates. */
class TelegramJobBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val prefs = PreferencesRepository(appContext).preferencesFlow.first()
                if (AutonomousTelegramJobService.shouldSchedule(prefs)) {
                    AutonomousTelegramJobService.schedule(appContext, wifiOnly = prefs.wifiOnlySync)
                }
            } catch (e: Exception) {
                Log.w(JOB_TAG, "Boot reschedule failed: ${e.javaClass.simpleName}")
            } finally {
                pendingResult.finish()
            }
        }
    }
}
