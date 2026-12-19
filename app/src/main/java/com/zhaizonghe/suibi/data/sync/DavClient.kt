package com.zhaizonghe.suibi.data.sync

import com.zhaizonghe.suibi.data.BackupArchive
import com.zhaizonghe.suibi.data.copyLimited
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.ProtocolException
import java.net.SocketTimeoutException
import java.net.URL
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*

internal const val CONNECT_MS = 15_000
internal const val IO_MS = 60_000

internal class DavError(val status: Int) : IOException()
internal class MissingVersion : IOException()
internal class InvalidBackup : IOException()

internal data class RemoteFile(val etag: String?, val modified: String?) {
    val version = etag?.let { "etag:$it" } ?: modified?.let { "date:$it" } ?: throw MissingVersion()

    fun guard(connection: HttpURLConnection) {
        when {
            etag != null && !etag.startsWith("W/") -> connection.setRequestProperty("If-Match", etag)
            modified != null -> connection.setRequestProperty("If-Unmodified-Since", modified)
            else -> throw MissingVersion()
        }
    }
}

internal class DavClient(
    config: DavConfig,
    private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    private val paths = DavPaths.from(config.server)
    private val authorization = "Basic " + Base64.getEncoder().encodeToString(
        "${config.account.trim()}:${config.password}".toByteArray(Charsets.UTF_8)
    )

    private suspend fun <T> request(
        address: String, method: String, action: suspend (HttpURLConnection) -> T
    ): T = withContext(Dispatchers.IO) {
        val connection = open(URL(address))
        try {
            connection.connectTimeout = CONNECT_MS
            connection.readTimeout = IO_MS
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.requestMethod = method
            connection.setRequestProperty("Authorization", authorization)
            connection.setRequestProperty("Accept-Encoding", "identity")
            connection.setRequestProperty("Cache-Control", "no-cache")
            action(connection)
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun directoryRequest(address: String, method: String): Int = try {
        request(address, method) {
            if (method == "PROPFIND") it.setRequestProperty("Depth", "0")
            it.responseCode
        }
    } catch (_: ProtocolException) {
        // 部分 Android 实现只允许标准 HTTP 方法。
        withContext(Dispatchers.IO) { directoryStatus(URL(address), method, authorization) }
    }

    suspend fun test() {
        val head = request(paths.base, "HEAD") { it.responseCode }
        val code = if (head == 405 || head == 501) directoryRequest(paths.base, "PROPFIND") else head
        if (code !in 200..299) throw DavError(code)
    }

    private fun HttpURLConnection.metadata(): RemoteFile? {
        val tag = getHeaderField("ETag")?.trim()?.takeIf { it.isNotEmpty() && it != "*" }
        val date = getHeaderField("Last-Modified")?.trim()?.takeIf(String::isNotEmpty)
        return if (tag == null && date == null) null else RemoteFile(tag, date)
    }

    suspend fun stat(): RemoteFile? = request(paths.backup, "HEAD") { connection ->
        when (val code = connection.responseCode) {
            404 -> null
            in 200..299 -> connection.metadata() ?: throw MissingVersion()
            else -> throw DavError(code)
        }
    }

    suspend fun download(expected: RemoteFile, destination: File) {
        request(paths.backup, "GET") { connection ->
            expected.guard(connection)
            val code = connection.responseCode
            if (code != 200) throw DavError(code)
            val received = connection.metadata()
            if (received != null && received.version != expected.version) throw DavError(412)
            val length = connection.contentLengthLong
            if (length > BackupArchive.ZIP_LIMIT) throw InvalidBackup()
            val copied = try {
                connection.inputStream.use { input ->
                    destination.outputStream().buffered().use { input.copyLimited(it, BackupArchive.ZIP_LIMIT) }
                }
            } catch (_: IllegalArgumentException) {
                throw InvalidBackup()
            }
            if (length >= 0 && copied != length) throw InvalidBackup()
        }
    }

    suspend fun upload(previous: RemoteFile?, source: File): RemoteFile {
        val code = directoryRequest(paths.directory, "MKCOL")
        if (code !in 200..299 && code != 405) throw DavError(code)
        val uploaded = request(paths.backup, "PUT") { connection ->
            if (previous == null) connection.setRequestProperty("If-None-Match", "*")
            else previous.guard(connection)
            connection.setRequestProperty("Content-Type", "application/zip")
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(source.length())
            connection.writeArchive(source)
            val status = connection.responseCode
            if (status !in 200..299) throw DavError(status)
            connection.metadata()
        }
        // 有些服务器不在 PUT 响应中返回文件版本。
        return if (uploaded?.etag != null) uploaded else stat() ?: throw DavError(404)
    }

    // HttpURLConnection 没有独立的写超时。只限制持续无进展的时间，允许大文件慢速上传。
    private suspend fun HttpURLConnection.writeArchive(file: File) = coroutineScope {
        val lastWrite = AtomicLong(System.nanoTime())
        val timedOut = AtomicBoolean()
        val watchdog = launch(Dispatchers.IO) {
            while (isActive) {
                delay(1_000)
                if ((System.nanoTime() - lastWrite.get()) / 1_000_000 >= IO_MS) {
                    timedOut.set(true)
                    disconnect()
                    break
                }
            }
        }
        try {
            outputStream.use { output ->
                file.inputStream().use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        lastWrite.set(System.nanoTime())
                    }
                }
            }
        } catch (e: IOException) {
            if (timedOut.get()) throw SocketTimeoutException()
            val code = runCatching { responseCode }.getOrNull()
            if (code != null && code >= 400) throw DavError(code)
            throw e
        } finally {
            watchdog.cancel()
        }
    }
}
