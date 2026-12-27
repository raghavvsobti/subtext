package app.subtext

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import java.io.File

/** Finds the newest screenshot so the keyboard can offer it. Nothing is copied until the user taps it. */
object Shots {
    class Shot(val id: Long, val uri: Uri, val at: Long, val mime: String)

    const val TTL = 10 * 60 * 1000L
    private const val PICKED = "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"

    /** SOME: Android shares only photos the user picked, so a new screenshot stays hidden. */
    enum class Access { ALL, SOME, NONE }

    val permission: String
        get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

    /** What to ask Android for. */
    val wanted: Array<String>
        get() = if (Build.VERSION.SDK_INT >= 34) arrayOf(permission, PICKED) else arrayOf(permission)

    fun access(c: Context): Access = when {
        c.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED -> Access.ALL
        Build.VERSION.SDK_INT >= 34 && c.checkSelfPermission(PICKED) == PackageManager.PERMISSION_GRANTED -> Access.SOME
        else -> Access.NONE
    }

    fun allowed(c: Context) = access(c) == Access.ALL

    fun latest(c: Context): Shot? {
        if (!allowed(c)) return null
        val since = (System.currentTimeMillis() - TTL) / 1000
        val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        @Suppress("DEPRECATION")
        val pathCol = if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH else MediaStore.Images.Media.DATA
        return try {
            c.contentResolver.query(base,
                arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media.MIME_TYPE, pathCol, MediaStore.Images.Media.DISPLAY_NAME),
                MediaStore.Images.Media.DATE_ADDED + " >= ?", arrayOf(since.toString()), MediaStore.Images.Media.DATE_ADDED + " DESC"
            )?.use { cur ->
                var n = 0
                while (cur.moveToNext() && n < 15) {
                    n++
                    val where = (cur.getString(3) ?: "") + "/" + (cur.getString(4) ?: "")
                    if (!where.contains("screenshot", true)) continue
                    val id = cur.getLong(0)
                    return@use Shot(id, ContentUris.withAppendedId(base, id), cur.getLong(1) * 1000, cur.getString(2) ?: "image/jpeg")
                }
                null
            }
        } catch (e: Exception) { null }
    }

    fun thumb(c: Context, s: Shot, px: Int): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 29) c.contentResolver.loadThumbnail(s.uri, Size(px, px), null) else null
    } catch (e: Exception) { null }

    /** Copies the screenshot into the app cache, so only this one picture is handed to the chat app. */
    fun copy(c: Context, s: Shot): File {
        val dir = File(c.cacheDir, "shots").apply { mkdirs() }
        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(3)?.forEach { it.delete() }
        val ext = when (s.mime) { "image/png" -> "png"; "image/webp" -> "webp"; else -> "jpg" }
        val f = File(dir, "shot_" + s.id + "." + ext)
        val src = c.contentResolver.openInputStream(s.uri) ?: throw java.io.IOException("unreadable")
        src.use { i -> f.outputStream().use { o -> i.copyTo(o) } }
        return f
    }
}
