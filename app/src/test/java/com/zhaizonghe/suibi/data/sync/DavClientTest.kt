package com.zhaizonghe.suibi.data.sync

import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DavClientTest {
    private val config = DavConfig("https://example.org/dav", "测试", "口令")

    private class Response(url: URL, val status: Int, val headers: Map<String, String>, val body: ByteArray) :
        HttpURLConnection(url) {
        val written = ByteArrayOutputStream()
        override fun setRequestMethod(value: String) { method = value }
        override fun getResponseCode() = status
        override fun getHeaderField(name: String?) = headers[name]
        override fun getInputStream() = body.inputStream()
        override fun getOutputStream() = written
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
    }

    private val answers = ArrayDeque<Response>()
    private val requests = mutableListOf<Response>()
    private val client = DavClient(config) { url ->
        val answer = answers.removeFirst()
        Response(url, answer.status, answer.headers, answer.body).also { requests += it }
    }

    private fun reply(code: Int, headers: Map<String, String> = emptyMap(), bytes: ByteArray = byteArrayOf()) {
        answers.addLast(Response(URL(config.server), code, headers, bytes))
    }

    @Test fun testConnectionUsesUtf8AndDoesNotFollowRedirects() = runBlocking {
        // 备份文件尚不存在时 404 也算认证通过。
        reply(404)
        client.test()
        assertEquals(listOf("PROPFIND"), requests.map { it.requestMethod })
        assertEquals("/dav/suibi/suibi-backup.zip", requests.last().url.path)
        val request = requests.last()
        assertFalse(request.instanceFollowRedirects)
        assertEquals("0", request.getRequestProperty("Depth"))
        val token = request.getRequestProperty("Authorization").removePrefix("Basic ")
        assertEquals("测试:口令", String(Base64.getDecoder().decode(token), Charsets.UTF_8))
    }

    @Test fun createsCollectionAndStreamsNewFileThenReadsVersion() = runBlocking {
        reply(404)
        reply(404)
        reply(404)
        reply(201)
        reply(201)
        reply(207, bytes = "<D:multistatus><D:response><D:propstat><D:prop>" +
            "<D:getetag>&quot;v1&quot;</D:getetag></D:prop></D:propstat></D:response></D:multistatus>"
            .toByteArray())
        val file = File.createTempFile("suibi", ".zip")
        try {
            val data = ByteArray(180_000) { it.toByte() }
            file.writeBytes(data)
            val remote = client.upload(client.stat(), file)
            assertEquals("etag:\"v1\"", remote.version)
            assertEquals(
                listOf("PROPFIND", "PROPFIND", "PROPFIND", "MKCOL", "PUT", "PROPFIND"),
                requests.map { it.requestMethod }
            )
            assertEquals("/dav/suibi/", requests[2].url.path)
            val put = requests[4]
            assertEquals("/dav/suibi/suibi-backup.zip", put.url.path)
            assertEquals("application/zip", put.getRequestProperty("Content-Type"))
            assertNull(put.getRequestProperty("If-None-Match"))
            assertArrayEquals(data, put.written.toByteArray())
        } finally {
            file.delete()
        }
    }

    @Test fun downloadAndDateFallback() = runBlocking {
        val date = "Mon, 01 Jun 2026 00:00:00 GMT"
        val headers = mapOf("Last-Modified" to date)
        val data = "测试数据".toByteArray()
        reply(207, bytes = "<D:multistatus><D:response><D:propstat><D:prop>" +
            "<D:getlastmodified>$date</D:getlastmodified></D:prop></D:propstat></D:response></D:multistatus>"
            .toByteArray())
        reply(200, headers, data)
        val file = File.createTempFile("suibi", ".zip")
        try {
            val current = checkNotNull(client.stat())
            assertEquals("date:$date", current.version)
            client.download(current, file)
            assertEquals("GET", requests.last().requestMethod)
            assertNull(requests.last().getRequestProperty("If-Unmodified-Since"))
            assertArrayEquals(data, file.readBytes())
        } finally {
            file.delete()
        }
    }

    @Test fun rejectsChangedVersionAndServerErrors() {
        val file = File.createTempFile("suibi", ".zip")
        try {
            reply(207)
            reply(412)
            val conflict = assertThrows(DavError::class.java) {
                runBlocking { client.upload(RemoteFile("\"v1\"", null), file) }
            }
            assertEquals(412, conflict.status)
            assertNull(requests.last().getRequestProperty("If-Match"))
            for (code in listOf(301, 401, 403, 507)) {
                reply(code)
                assertEquals(code, assertThrows(DavError::class.java) { runBlocking { client.stat() } }.status)
            }
            reply(207)
            assertThrows(MissingVersion::class.java) { runBlocking { client.stat() } }
        } finally {
            file.delete()
        }
    }
}
