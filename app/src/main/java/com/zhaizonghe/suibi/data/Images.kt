package com.zhaizonghe.suibi.data

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

internal const val PHOTO_LIMIT = 100L * 1024 * 1024

internal fun InputStream.copyLimited(output: OutputStream, max: Long): Long {
    val buffer = ByteArray(32 * 1024)
    var total = 0L
    while (true) {
        val read = read(buffer)
        if (read < 0) break
        total += read
        require(total <= max)
        output.write(buffer, 0, read)
    }
    return total
}

internal class Images(private val context: Context) {
    private val directory = File(context.filesDir, "images")
    private val cameraDirectory = File(context.cacheDir, "camera")

    fun file(name: String): File {
        require(name.isNotBlank() && name != "." && name != ".." &&
            '/' !in name && '\\' !in name && '\u0000' !in name)
        return File(directory, name)
    }

    fun cameraUri(): Uri {
        cameraDirectory.mkdirs()
        val photo = File.createTempFile("photo-", ".jpg", cameraDirectory)
        return FileProvider.getUriForFile(context, "${context.packageName}.files", photo)
    }

    fun read(uri: Uri): String {
        require(uri.scheme == "content")
        return checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            create { output -> input.copyLimited(output, PHOTO_LIMIT) }
        }
    }

    fun create(write: (OutputStream) -> Unit): String {
        directory.mkdirs()
        val file = file(UUID.randomUUID().toString() + ".img")
        check(file.createNewFile())
        try {
            file.outputStream().buffered().use(write)
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, options)
            require(options.outWidth > 0 && options.outHeight > 0)
            return file.name
        } catch (error: Throwable) {
            file.delete()
            throw error
        }
    }

    fun cleanUnused(keep: Set<String>) {
        directory.listFiles()?.filter { it.isFile && it.name !in keep }?.forEach { it.delete() }
        val yesterday = System.currentTimeMillis() - 86_400_000
        cameraDirectory.listFiles()?.filter { it.lastModified() < yesterday }?.forEach { it.delete() }
    }
}
