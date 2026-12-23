package app.subtext

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Over-the-air updates from GitHub releases. CI attaches subtext.apk and update.json to each release.
 * The download must match the checksum, and Android itself refuses an APK signed with a different key.
 */
object Updater {
    private const val BASE = "https://github.com/raghavvsobti/subtext/releases/latest/download/"

    class Info(val code: Long, val name: String, val sha256: String, val notes: String)

    fun parse(json: String): Info? = try {
        val o = JSONObject(json)
        val sha = o.getString("sha256").lowercase()
        if (sha.matches(Regex("[0-9a-f]{64}"))) Info(o.getLong("versionCode"), o.getString("versionName"), sha, o.optString("notes")) else null
    } catch (e: Exception) { null }

    fun currentCode(c: Context): Long = c.packageManager.getPackageInfo(c.packageName, 0).let {
        if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong()
    }
    fun currentName(c: Context): String = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "?"

    private fun open(url: String): HttpURLConnection {
        val con = URL(url).openConnection() as HttpURLConnection
        con.connectTimeout = 15000
        con.readTimeout = 60000
        if (con.responseCode !in 200..299) { val code = con.responseCode; con.disconnect(); throw IOException(if (code == 404) "No release found yet." else "GitHub error $code.") }
        if (con.url.protocol != "https") { con.disconnect(); throw IOException("Insecure download refused.") }
        return con
    }

    /** Asks GitHub for the newest release and remembers it. Returns it when it is newer than this app. */
    fun check(c: Context): Info? {
        val con = open(BASE + "update.json")
        val body = try { con.inputStream.bufferedReader().use { it.readText() } } finally { con.disconnect() }
        val info = parse(body) ?: throw IOException("The update file is unreadable.")
        Store.setStr(c, "upd_json", body)
        Store.setStr(c, "upd_at", System.currentTimeMillis().toString())
        return info.takeIf { it.code > currentCode(c) }
    }

    fun known(c: Context): Info? = parse(Store.str(c, "upd_json"))?.takeIf { it.code > currentCode(c) }
    fun checkedAt(c: Context): Long = Store.str(c, "upd_at").toLongOrNull() ?: 0

    fun download(c: Context, info: Info): File {
        val f = File(c.cacheDir, "update.apk")
        val md = MessageDigest.getInstance("SHA-256")
        val con = open(BASE + "subtext.apk")
        try {
            con.inputStream.use { i -> f.outputStream().use { o ->
                val buf = ByteArray(64 * 1024)
                while (true) { val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n); o.write(buf, 0, n) }
            } }
        } finally { con.disconnect() }
        if (md.digest().joinToString("") { "%02x".format(it) } != info.sha256) { f.delete(); throw IOException("The download did not match its checksum. Try again.") }
        return f
    }

    /** Hands the APK to Android. The first time Android asks. Later updates can go through without a prompt on Android 12 and up. */
    fun install(c: Context, apk: File) {
        val pi = c.packageManager.packageInstaller
        val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        p.setAppPackageName(c.packageName)
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        val id = pi.createSession(p)
        pi.openSession(id).use { s ->
            s.openWrite("subtext", 0, apk.length()).use { o -> apk.inputStream().use { it.copyTo(o) }; s.fsync(o) }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            s.commit(PendingIntent.getBroadcast(c, id, Intent(c, UpdateReceiver::class.java), flags).intentSender)
        }
    }

    /** A daily look, on Wi-Fi while the phone charges and rests. */
    fun schedule(c: Context) {
        val js = c.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler
        if (js.getPendingJob(7) != null) return
        js.schedule(JobInfo.Builder(7, ComponentName(c, UpdateJob::class.java))
            .setPeriodic(24 * 60 * 60 * 1000L).setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
            .setRequiresCharging(true).setRequiresDeviceIdle(true).build())
    }
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        when (val st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION") val ask = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                Store.setStr(c, "upd_state", "Android needs your OK. Tap Update again.")
                try { c.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
            }
            PackageInstaller.STATUS_SUCCESS -> Store.setStr(c, "upd_state", "")
            PackageInstaller.STATUS_FAILURE_ABORTED -> Store.setStr(c, "upd_state", "Update cancelled.")
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                Store.setStr(c, "upd_state", "This copy was signed with another key. Uninstall it, then install from the website.")
            else -> Store.setStr(c, "upd_state", "Update failed ($st). " + (i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "").take(80))
        }
    }
}

class UpdateJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        Thread {
            try {
                val info = Updater.check(this)
                if (info != null && Store.flag(this, "upd_auto", false) && packageManager.canRequestPackageInstalls())
                    Updater.install(this, Updater.download(this, info))
            } catch (e: Exception) { }
            jobFinished(p, false)
        }.start()
        return true
    }
    override fun onStopJob(p: JobParameters) = false
}
