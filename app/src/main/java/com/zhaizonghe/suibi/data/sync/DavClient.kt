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
internal const val USER_AGENT = "Suibi/1.3.1 (Android; WebDAV)"

internal class DavError(val status: Int) : IOException()
internal class MissingVersion : IOException()
internal class InvalidBackup : IOException()

internal data class RemoteFile(val etag: String?, val modified: String?) {
    val version = etag?.let { "etag:$it" } ?: modified?.let { "date:$it" } ?: throw MissingVersion()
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
            connection.setRequestProperty("User-Agent", USER_AGENT)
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

    // 坚果云对集合的 HEAD 返回 403，连接与状态探测统一走 PROPFIND。
    // 返回 null 表示系统拒绝 WebDAV 扩展方法，调用方回退 HEAD。
    private suspend fun propfind(address: String): Pair<Int, String>? = try {
        request(address, "PROPFIND") { connection ->
            connection.setRequestProperty("Depth", "0")
            val code = connection.responseCode
            val body = if (code in 200..299) {
                connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            } else ""
            code to body
        }
    } catch (_: ProtocolException) {
        null
    }

    suspend fun test() {
        val found = propfind(paths.base)
        val code = when {
            found == null -> request(paths.base, "HEAD") { it.responseCode }
            found.first == 405 || found.first == 501 ->
                request(paths.base, "HEAD") { it.responseCode }
            else -> found.first
        }
        if (code !in 200..299) throw DavError(code)
    }

    private fun HttpURLConnection.metadata(): RemoteFile? {
        val tag = getHeaderField("ETag")?.trim()?.takeIf { it.isNotEmpty() && it != "*" }
        val date = getHeaderField("Last-Modified")?.trim()?.takeIf(String::isNotEmpty)
        return if (tag == null && date == null) null else RemoteFile(tag, date)
    }

    suspend fun stat(): RemoteFile? {
        val found = propfind(paths.backup)
        if (found != null && found.first != 405 && found.first != 501) {
            return when (val code = found.first) {
                404 -> null
                in 200..299 -> parseVersion(found.second) ?: throw MissingVersion()
                else -> throw DavError(code)
            }
        }
        return request(paths.backup, "HEAD") { connection ->
            when (val code = connection.responseCode) {
                404 -> null
                in 200..299 -> connection.metadata() ?: throw MissingVersion()
                else -> throw DavError(code)
            }
        }
    }

    private fun parseVersion(xml: String): RemoteFile? {
        fun field(name: String) = Regex(
            "<[^>]*$name[^>]*>([^<]*)</", RegexOption.IGNORE_CASE
        ).find(xml)?.groupValues?.get(1)?.trim()
            ?.replace("&quot;", "\"")?.replace("&apos;", "'")
            ?.replace("&lt;", "<")?.replace("&gt;", ">")?.replace("&amp;", "&")
            ?.takeIf { it.isNotEmpty() && it != "*" }
        val tag = field("getetag")
        val date = field("getlastmodified")
        return if (tag == null && date == null) null else RemoteFile(tag, date)
    }

    suspend fun download(expected: RemoteFile, destination: File) {
        request(paths.backup, "GET") { connection ->
            // 不发条件头：坚果云对 If-Match/If-Unmodified-Since 返回 403。
            // 版本一致性靠下载前 stat 与响应头比对保证。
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

    // 坚果云对已存在目录的 MKCOL 可能返回 403：先探测，存在就跳过创建；
    // 创建被拒时再探测一次，目录在就继续上传。
    private suspend fun ensureDirectory() {
        val found = propfind(paths.directory)
        if (found != null && found.first in 200..299) return
        if (found != null && found.first != 404 && found.first != 405 && found.first != 501) {
            throw DavError(found.first)
        }
        val code = directoryRequest(paths.directory, "MKCOL")
        if (code in 200..299 || code == 405) return
        val again = propfind(paths.directory)
        if (again != null && again.first in 200..299) return
        throw DavError(code)
    }

    suspend fun upload(previous: RemoteFile?, source: File): RemoteFile {
        ensureDirectory()
        val uploaded = request(paths.backup, "PUT") { connection ->
            // 不发条件头（坚果云返回 403）；覆盖前已由 stat + 冲突逻辑确认。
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
