package it.radiosdr

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.File

/** Crea file pubblici per le registrazioni (Musica/RadioSDR e Download/RadioSDR). */
object MediaFiles {
    class Target(val uri: Uri?, val fd: Int, val where: String)

    fun create(ctx: Context, name: String, audio: Boolean): Target? = try {
        if (Build.VERSION.SDK_INT >= 29) {
            val dir = (if (audio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_DOWNLOADS) + "/RadioSDR"
            val cv = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "audio/wav")
                put(MediaStore.MediaColumns.RELATIVE_PATH, dir)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val coll = if (audio) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = ctx.contentResolver.insert(coll, cv) ?: throw IllegalStateException("insert")
            val pfd = ctx.contentResolver.openFileDescriptor(uri, "rw") ?: throw IllegalStateException("open")
            Target(uri, pfd.detachFd(), if (audio) "Musica/RadioSDR" else "Download/RadioSDR")
        } else {
            val d = ctx.getExternalFilesDir(if (audio) Environment.DIRECTORY_MUSIC else Environment.DIRECTORY_DOWNLOADS)!!
            val f = File(d, name)
            val pfd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_TRUNCATE)
            Target(null, pfd.detachFd(), d.absolutePath)
        }
    } catch (e: Exception) { null }

    fun finish(ctx: Context, uri: Uri?) {
        if (uri == null || Build.VERSION.SDK_INT < 29) return
        try {
            ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (_: Exception) {}
    }
}
