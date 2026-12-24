package app.subtext

import android.Manifest
import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Reads codes from recent SMS. Needs the SMS permission. */
object SmsCodes {
    fun allowed(c: Context) = c.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    fun scan(c: Context) {
        if (!allowed(c) || !Store.flag(c, "otp")) return
        val since = System.currentTimeMillis() - Otp.TTL
        try {
            c.contentResolver.query(Uri.parse("content://sms/inbox"), arrayOf("body", "date"),
                "date > ?", arrayOf(since.toString()), "date DESC")?.use { cur ->
                var n = 0
                while (cur.moveToNext() && n < 6) {
                    n++
                    val code = Otp.find(cur.getString(0) ?: continue) ?: continue
                    Otp.post(code, "Messages", cur.getLong(1))
                    return
                }
            }
        } catch (e: Exception) { }
    }
}

/** Plain text of a notification, for code detection. */
fun notificationText(n: Notification): String {
    val e = n.extras ?: return n.tickerText?.toString() ?: ""
    val sb = StringBuilder()
    fun add(cs: CharSequence?) { if (!cs.isNullOrBlank()) sb.append(cs).append('\n') }
    add(e.getCharSequence(Notification.EXTRA_TITLE))
    add(e.getCharSequence(Notification.EXTRA_TEXT))
    add(e.getCharSequence(Notification.EXTRA_BIG_TEXT))
    add(e.getCharSequence(Notification.EXTRA_SUB_TEXT))
    e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { add(it) }
    @Suppress("DEPRECATION")
    e.getParcelableArray(Notification.EXTRA_MESSAGES)?.forEach { (it as? Bundle)?.getCharSequence("text")?.let { t -> add(t) } }
    add(n.tickerText)
    return sb.toString()
}

fun appLabel(c: Context, pkg: String): String = try {
    c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(pkg, 0)).toString()
} catch (e: Exception) { pkg }

/** Catches codes in new notifications: SMS, email, WhatsApp, banking apps. */
class OtpListener : NotificationListenerService() {
    companion object {
        @Volatile private var connected = false
        private var askedAt = 0L

        /** Android sometimes leaves the listener unbound after an app update. Ask for it back, once a minute at most. */
        fun wake(c: Context) {
            val now = android.os.SystemClock.elapsedRealtime()
            if (connected || (askedAt != 0L && now - askedAt < 60_000)) return
            val on = android.provider.Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners") ?: ""
            if (!on.contains(c.packageName)) return
            askedAt = now
            try { requestRebind(android.content.ComponentName(c, OtpListener::class.java)) } catch (e: Exception) { }
        }
    }

    override fun onListenerDisconnected() { connected = false }

    override fun onListenerConnected() {
        connected = true
        try {
            activeNotifications?.sortedBy { it.postTime }?.forEach { handle(it) }
        } catch (e: Exception) { }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) { if (sbn != null) handle(sbn) }

    private fun handle(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName || !Store.flag(this, "otp")) return
        val code = Otp.find(notificationText(sbn.notification)) ?: return
        Otp.post(code, appLabel(this, sbn.packageName), sbn.postTime)
    }
}
