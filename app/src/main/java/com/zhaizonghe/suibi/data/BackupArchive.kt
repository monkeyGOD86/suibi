package com.zhaizonghe.suibi.data

import android.content.Context
import android.net.Uri
import java.io.*
import java.util.zip.*

internal class BackupArchive(private val context: Context, private val images: Images) {
    private val resolver = context.contentResolver

    fun export(uri: Uri, notes: List<NoteEntity>) {
        require(uri.scheme == "content")
        write(notes) { checkNotNull(resolver.openOutputStream(uri, "wt")) }
    }

    fun write(notes: List<NoteEntity>, destination: () -> OutputStream) {
        val json = BackupJson.encode(notes)
        require(json.size <= JSON_LIMIT)
        val names = notes.flatMap { it.imageNames }.distinct()
        require(names.size <= IMAGE_COUNT && names.sumOf { images.file(it).length() } + json.size <= DATA_LIMIT)
        ZipOutputStream(destination().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("notes.json"))
            zip.write(json)
            zip.closeEntry()
            names.forEach { name ->
                zip.putNextEntry(ZipEntry("images/$name"))
                images.file(name).inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    // 使用中央目录核对条目和大小。任何用户提供的路径都不会直接用于写文件。
    fun prepare(uri: Uri): List<NoteEntity> {
        require(uri.scheme == "content")
        val temp = File.createTempFile("backup-", ".zip", context.cacheDir)
        try {
            checkNotNull(resolver.openInputStream(uri)).use { input ->
                temp.outputStream().buffered().use { input.copyLimited(it, ZIP_LIMIT) }
            }
            return prepare(temp)
        } finally {
            temp.delete()
        }
    }

    fun prepare(temp: File): List<NoteEntity> {
        val renamed = mutableMapOf<String, String>()
        try {
            require(temp.length() in 1L..ZIP_LIMIT)
            return ZipFile(temp).use { zip ->
                require(zip.size() in 1..(IMAGE_COUNT + 2))
                val entries = mutableMapOf<String, ZipEntry>()
                var remaining = DATA_LIMIT
                for (entry in zip.entries()) {
                    require(entry.size in 0L..remaining)
                    remaining -= entry.size
                    require(entries.put(entry.name, entry) == null)
                }
                entries.remove("images/")?.let { require(it.size == 0L) }
                val metadata = requireNotNull(entries.remove("notes.json"))
                val bytes = ByteArrayOutputStream()
                zip.extract(metadata, bytes, JSON_LIMIT)
                val notes = BackupJson.decode(bytes.toByteArray())
                val names = notes.flatMap { it.imageNames }.toSet()
                require(entries.size == names.size)
                for (name in names) {
                    images.file(name) // 校验只含文件名
                    val entry = requireNotNull(entries["images/$name"])
                    renamed[name] = images.create { output -> zip.extract(entry, output, PHOTO_LIMIT) }
                }
                notes.map { note -> note.copy(imageNames = note.imageNames.map(renamed::getValue)) }
            }
        } catch (error: Throwable) {
            renamed.values.forEach { images.file(it).delete() }
            throw error
        }
    }

    private fun ZipFile.extract(entry: ZipEntry, output: OutputStream, limit: Long) {
        require(entry.size in 1L..limit)
        val crc = CRC32()
        CheckedInputStream(getInputStream(entry), crc).use {
            require(it.copyLimited(output, entry.size) == entry.size)
        }
        require(crc.value == entry.crc)
    }

    companion object {
        private const val JSON_LIMIT = 16L * 1024 * 1024
        private const val DATA_LIMIT = 2L * 1024 * 1024 * 1024
        private const val IMAGE_COUNT = 20_000
        const val ZIP_LIMIT = DATA_LIMIT + 32L * 1024 * 1024
    }
}
