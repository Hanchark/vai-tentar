package app.vaitentar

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
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/** Optional "result is out" notice: a periodic WorkManager job that asks the Caixa API after the draw times. */
object Notify {
    const val CHANNEL = "resultados"
    const val WORK = "vt-result-check"
    const val EXTRA_LOTTERY = "open_lottery"
    private val SP: TimeZone = TimeZone.getTimeZone("America/Sao_Paulo")

    fun canPost(c: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        return NotificationManagerCompat.from(c).areNotificationsEnabled()
    }

    fun needsPermissionPrompt(c: Context) = Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(c, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED

    fun ensureChannel(c: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = c.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, "Resultados dos sorteios", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Avisa quando sai o resultado e se algum jogo seu premiou."
                })
            }
        }
    }

    /** Runs hourly; the worker itself only calls the API after the draw time on draw days. */
    fun schedule(c: Context) {
        val req = PeriodicWorkRequestBuilder<ResultWorker>(1, TimeUnit.HOURS, 30, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun cancel(c: Context) { WorkManager.getInstance(c).cancelUniqueWork(WORK) }

    /** Marks everything known today as already announced, so only future results trigger a notice. */
    fun markCurrentAsSeen(c: Context) {
        val p = c.getSharedPreferences("vt_notify", Context.MODE_PRIVATE).edit()
        for (l in Lotteries.all) p.putInt(l.id + "_last", DrawStore.of(l).latest?.number ?: 0)
        p.apply()
    }

    /** São Paulo clock: is it past the usual time at which the result of this lottery is published? */
    fun due(lot: Lottery, nextDate: String?, nowMs: Long = System.currentTimeMillis()): Boolean {
        val cal = Calendar.getInstance(SP).apply { timeInMillis = nowMs }
        val today = cal.get(Calendar.YEAR) * 10000 + (cal.get(Calendar.MONTH) + 1) * 100 + cal.get(Calendar.DAY_OF_MONTH)
        val next = nextDate?.takeIf { it.isNotBlank() }?.let { Draw.dateKey(it) } ?: 0
        if (next in 1 until today) return true            // missed a draw day: catch up any time
        if (next > today) return false                    // no draw today
        val minutes = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val sunday = cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
        val from = if (lot.id != "quina") 20 * 60 + 30 else if (sunday) 11 * 60 + 30 else 21 * 60 + 10   // Quina: weekdays from 21h, Sundays from 11h
        return minutes >= from
    }

    class Notice(val lot: Lottery, val title: String, val text: String)

    /** Fetches new results (if due or forced) and builds the notices. Blocking. */
    fun check(c: Context, force: Boolean, only: Lottery? = null): List<Notice> {
        DrawStore.load(c)
        val seen = c.getSharedPreferences("vt_notify", Context.MODE_PRIVATE)
        val out = ArrayList<Notice>()
        val wanted = Settings.notifyLotteries(c)
        for (lot in Lotteries.all) {
            if (only != null) { if (lot != only) continue } else if (lot.id !in wanted) continue
            val data = DrawStore.of(lot)
            if (!force && !due(lot, data.next?.date)) continue
            val before = seen.getInt(lot.id + "_last", data.latest?.number ?: 0)
            if (data.update(c).isFailure) continue
            val latest = data.latest ?: continue
            val fresh = data.draws.filter { it.number > before }.takeLast(10)
            val toReport = if (fresh.isNotEmpty()) fresh else if (force) listOf(latest) else emptyList()
            if (toReport.isEmpty()) continue
            val games = Games.list(c, lot)
            val lines = ArrayList<String>()
            for (d in toReport) {
                games.forEachIndexed { i, g ->
                    val r = Games.check(g, d)
                    if (r.wins) lines += "Concurso ${d.number}: seu jogo ${i + 1} fez ${r.tier}!"
                }
            }
            val shown = toReport.last()
            val numbers = shown.nums.joinToString(" ") { it.toString().padStart(2, '0') }
            val title = (if (force && fresh.isEmpty()) "Teste: " else "") + "${lot.name}, concurso ${shown.number}"
            val text = if (lines.isNotEmpty()) lines.joinToString("\n") + "\nSaiu: $numbers"
            else if (games.isEmpty()) "Saiu: $numbers"
            else "Saiu: $numbers. Nenhum dos seus ${games.size} jogos premiou."
            out += Notice(lot, title, text)
            if (!force || fresh.isNotEmpty()) seen.edit().putInt(lot.id + "_last", latest.number).apply()
        }
        Settings.setLastCheck(c, System.currentTimeMillis())
        return out
    }

    fun post(c: Context, notices: List<Notice>) {
        if (notices.isEmpty() || !canPost(c)) return
        ensureChannel(c)
        notices.forEach { n ->
            val open = Intent(c, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_LOTTERY, n.lot.id)
            }
            val pi = PendingIntent.getActivity(c, n.lot.id.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val nb = NotificationCompat.Builder(c, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(n.title)
                .setContentText(n.text.lineSequence().first())
                .setStyle(NotificationCompat.BigTextStyle().bigText(n.text))
                .setContentIntent(pi).setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            try { NotificationManagerCompat.from(c).notify(1000 + Lotteries.all.indexOf(n.lot), nb.build()) } catch (e: SecurityException) { }
        }
    }
}

class ResultWorker(c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result {
        val c = applicationContext
        if (!Settings.notifyOn(c)) return Result.success()
        val notices = Notify.check(c, false)
        Notify.post(c, notices)
        return Result.success()
    }
}
