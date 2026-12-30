package com.sorteragent.app.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.sorteragent.app.R
import com.sorteragent.app.data.Identity
import com.sorteragent.app.ui.MainActivity

object Notifications {
    const val CH_RESULT = "result"
    const val CH_PROGRESS = "progress"
    const val ID_PROGRESS = 1002
    const val ID_DONE = 1003
    private const val ID_DONE_BASE = 20000
    const val ID_ASK_AI = 1004

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_RESULT, "Run summaries", NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CH_PROGRESS, "Sorting progress", NotificationManager.IMPORTANCE_LOW))
    }

    fun canPost(ctx: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Tapping a summary opens the run history, so earlier summaries can still be read. */
    private fun open(ctx: Context) = PendingIntent.getActivity(ctx, 0, Intent(ctx, com.sorteragent.app.ui.HistoryActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

    fun progress(ctx: Context, text: String, cur: Int, max: Int) =
        NotificationCompat.Builder(ctx, CH_PROGRESS).setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(Identity.agentName(ctx)).setContentText(text).setOngoing(true).setOnlyAlertOnce(true)
            .setProgress(max, cur, max == 0).build()

    /** Each summary gets its own id, so a new run does not replace an earlier summary still in the shade. */
    private fun nextDoneId() = ID_DONE_BASE + ((System.currentTimeMillis() / 1000) % 100000).toInt()

    fun done(ctx: Context, title: String, text: String) {
        if (!canPost(ctx)) return
        NotificationManagerCompat.from(ctx).notify(nextDoneId(), NotificationCompat.Builder(ctx, CH_RESULT)
            .setSmallIcon(R.drawable.ic_notify).setContentTitle(title).setContentText(text.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open(ctx)).setAutoCancel(true).build())
    }

    /** "Ask" AI mode: offer pass 2 after the offline pass has finished. */
    fun askAi(ctx: Context, n: Int) {
        if (!canPost(ctx)) return
        val yes = PendingIntent.getBroadcast(ctx, 7, Intent(ctx, ActionReceiver::class.java).setAction(ActionReceiver.ACTION_AI),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        NotificationManagerCompat.from(ctx).notify(ID_ASK_AI, NotificationCompat.Builder(ctx, CH_RESULT)
            .setSmallIcon(R.drawable.ic_notify).setContentTitle(Identity.agentName(ctx))
            .setContentText("$n unclear item(s) left after offline sorting. Ask Gemini to read them?")
            .setContentIntent(open(ctx)).setAutoCancel(true)
            .addAction(0, "Ask Gemini now", yes).build())
    }
}
