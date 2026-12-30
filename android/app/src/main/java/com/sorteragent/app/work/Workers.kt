package com.sorteragent.app.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.work.*
import com.sorteragent.app.core.Duplicates
import com.sorteragent.app.core.RunRecord
import com.sorteragent.app.data.*
import java.util.concurrent.TimeUnit

object Scheduler {
    const val SCHEDULED = "scheduled_run"
    const val RUN = "run_now"
    const val AI = "ai_pass"

    /** Re-arms the optional schedule planner (or cancels it when the user turned it off). */
    fun apply(ctx: Context) {
        val wm = WorkManager.getInstance(ctx)
        val next = Prefs(ctx).schedule.nextRunMs(System.currentTimeMillis())
        if (next == null) { wm.cancelUniqueWork(SCHEDULED); return }
        val req = OneTimeWorkRequestBuilder<RunWorker>().setInputData(workDataOf("trigger" to "Schedule", "resched" to true))
            .setInitialDelay(next - System.currentTimeMillis(), TimeUnit.MILLISECONDS).build()
        wm.enqueueUniqueWork(SCHEDULED, ExistingWorkPolicy.REPLACE, req)
    }

    fun runNow(ctx: Context, trigger: String = "Manual") {
        val req = OneTimeWorkRequestBuilder<RunWorker>().setInputData(workDataOf("trigger" to trigger))
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(RUN, ExistingWorkPolicy.KEEP, req)
    }

    /**
     * Chains the next batch after the current run. APPEND_OR_REPLACE is required here: this is called from inside
     * the running worker, and KEEP would see that unfinished work and silently drop the continuation.
     */
    fun continueRun(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<RunWorker>().setInputData(workDataOf("trigger" to "Continue")).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(RUN, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }

    fun aiNow(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<AiWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork(AI, ExistingWorkPolicy.KEEP, req)
    }
}

abstract class BaseWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    protected fun info(text: String, cur: Int, max: Int): ForegroundInfo {
        val n = Notifications.progress(applicationContext, text, cur, max)
        return ForegroundInfo(Notifications.ID_PROGRESS, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }
    override suspend fun getForegroundInfo() = info("Preparing…", 0, 0)
    protected fun throttled(label: String): (Int, Int) -> Unit { var last = 0L; return { c, m ->
        val now = System.currentTimeMillis(); if (now - last > 1500) { last = now; setForegroundAsync(info("$label $c of $m", c, m)) } } }

    protected fun failRecord(trigger: String, what: String, e: Throwable): RunRecord { val now = System.currentTimeMillis()
        return RunRecord(now, now, "-", trigger, emptyMap(), emptyMap(), 0, 0, 0, 0, 0, 0, 0, 0, emptyList(), listOf("$what failed: ${e.javaClass.simpleName} ${e.message ?: ""}".trim()), emptyList()) }

    /** Reports are ALWAYS written at the end, whatever happened before. */
    protected fun finish(day: String, title: String, lines: List<String>) {
        val problems = try { ReportWriter(applicationContext).writeAll(day) } catch (e: Exception) { listOf("Reports failed: ${e.message}") }
        val loc = ReportWriter(applicationContext).loc
        val text = (lines + problems + "Report: ${loc.rel(loc.xlsx)}" + "Today's log: ${loc.rel(loc.dailyLog(day))}").joinToString("\n")
        Prefs(applicationContext).apply { lastRunMs = System.currentTimeMillis(); lastRunSummary = text }
        try { Store(applicationContext).addHistory(title, text) } catch (_: Exception) {}
        Notifications.done(applicationContext, title, text)
    }
}

/** Full run: pass 1 (offline) → [pass 2 if allowed, only after everything else is sorted] → WhatsApp → reports → notification. */
class RunWorker(ctx: Context, params: WorkerParameters) : BaseWorker(ctx, params) {
    override suspend fun doWork(): Result {
        try { setForeground(info("Looking for new images…", 0, 0)) } catch (_: Exception) {}
        val ctx = applicationContext; val prefs = Prefs(ctx); val store = Store(ctx)
        val trigger = inputData.getString("trigger") ?: "Manual"
        val day = ReportWriter.today(); val lines = ArrayList<String>()
        try {
            var p1: Engine.Pass1Result? = null
            try {
                p1 = Engine(ctx).pass1(trigger, throttled("Reading image"))
                store.addRun(day, p1.record)
                val r = p1.record
                store.addLedger("Sort ($trigger)", sorted = r.sortedByFolder.values.sum() - r.unclearQueued, unsorted = r.unclearQueued,
                    note = "scanned " + r.scannedByFolder.values.sum() + ", left in place " + r.leftInPlace + (if (r.errors.isNotEmpty()) ", errors " + r.errors.size else ""))
                lines.add("Scanned ${r.scannedByFolder.values.sum()}, sorted ${r.sortedByFolder.values.sum()} (${r.mode.lowercase()}), " +
                    "left ${r.leftInPlace} in place, ${r.unclearQueued} to Unclear" + if (r.errors.isNotEmpty()) ", ${r.errors.size} error(s)" else "")
            } catch (e: Throwable) { store.addRun(day, failRecord(trigger, "Offline sorting", e)); lines.add("Offline sorting stopped: ${e.message}") }

            // Pass 2 strictly after pass 1 has nothing left to sort
            if (p1 != null && p1.remaining == 0 && p1.unclearTotal > 0) {
                when {
                    prefs.aiMode == "auto" && prefs.aiAllowed -> try {
                        val r = AiPass(ctx).run("Pass 2 (Gemini)", throttled("Asking Gemini about item"))
                        store.addRun(day, r); lines.add("Gemini clarified ${r.aiResolved} of ${p1.unclearTotal} unclear item(s)." + r.notes.joinToString(" ", " "))
                    } catch (e: Throwable) { store.addRun(day, failRecord("Pass 2 (Gemini)", "Gemini pass", e)); lines.add("Gemini pass failed: ${e.message}") }
                    prefs.aiMode == "ask" && prefs.aiAllowed -> { Notifications.askAi(ctx, p1.unclearTotal); lines.add("${p1.unclearTotal} unclear item(s): tap “Ask Gemini” to clarify them.") }
                    else -> lines.add("${p1.unclearTotal} item(s) wait in sorted/Unclear (offline only).")
                }
            }

            if (prefs.whatsappEnabled) try {
                val r = WhatsAppDedup(ctx).run(trigger, day); store.addRun(day, r)
                lines.add("WhatsApp: ${r.duplicatesHeld} exact duplicate(s) (${Duplicates.human(r.duplicateBytes)}) moved to holding — approve the list to delete.")
            } catch (e: Throwable) { store.addRun(day, failRecord(trigger, "WhatsApp duplicate check", e)); lines.add("WhatsApp check failed: ${e.message}") }

            if (p1 != null && p1.remaining > 0) { lines.add("${p1.remaining} more image(s) continue in the next batch."); Scheduler.continueRun(ctx) }
        } finally {
            finish(day, "${Identity.agentName(ctx)}: run finished", lines)
            if (inputData.getBoolean("resched", false)) Scheduler.apply(ctx)
        }
        return Result.success()
    }
}

class AiWorker(ctx: Context, params: WorkerParameters) : BaseWorker(ctx, params) {
    override suspend fun doWork(): Result {
        try { setForeground(info("Asking Gemini about unclear items…", 0, 0)) } catch (_: Exception) {}
        val ctx = applicationContext; val day = ReportWriter.today(); val lines = ArrayList<String>()
        try {
            val r = AiPass(ctx).run("Pass 2 (Gemini)", throttled("Asking Gemini about item"))
            Store(ctx).addRun(day, r)
            Store(ctx).addLedger("AI pass", sorted = r.aiResolved, unsorted = Engine(ctx).unclearCount())
            lines.add("Gemini clarified ${r.aiResolved} unclear item(s) and the report rows were updated." + r.notes.joinToString(" ", " "))
            if (r.errors.isNotEmpty()) lines.add("${r.errors.size} problem(s): ${r.errors.first()}")
        } catch (e: Throwable) { Store(ctx).addRun(day, failRecord("Pass 2 (Gemini)", "Gemini pass", e)); lines.add("Gemini pass failed: ${e.message}") }
        finally { finish(day, "${Identity.agentName(ctx)}: Gemini pass finished", lines) }
        return Result.success()
    }
}

class ActionReceiver : BroadcastReceiver() {
    companion object { const val ACTION_AI = "com.sorteragent.app.AI" }
    override fun onReceive(ctx: Context, intent: Intent) {
        NotificationManagerCompat.from(ctx).cancel(Notifications.ID_ASK_AI)
        if (intent.action == ACTION_AI) Scheduler.aiNow(ctx)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) { Scheduler.apply(ctx) }
}
