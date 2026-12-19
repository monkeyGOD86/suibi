package com.zhaizonghe.suibi.data.sync

import java.io.IOException
import java.net.Socket
import java.net.URL
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

// 仅在系统 URLConnection 拒绝 WebDAV 扩展方法时使用。沿用系统信任库和 HTTPS 主机名校验。
internal fun directoryStatus(url: URL, method: String, authorization: String): Int {
    require(url.protocol == "https" && method in setOf("MKCOL", "PROPFIND"))
    val port = if (url.port == -1) 443 else url.port
    val host = url.host.removeSurrounding("[", "]")
    val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
    Socket().use { tcp ->
        tcp.connect(java.net.InetSocketAddress(host, port), CONNECT_MS)
        tcp.soTimeout = IO_MS
        (factory.createSocket(tcp, host, port, true) as SSLSocket).use { tls ->
            tls.soTimeout = IO_MS
            tls.sslParameters = tls.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
            tls.startHandshake()
            val headers = buildString {
                append("$method ${url.path} HTTP/1.1\r\nHost: ${url.authority}\r\n")
                append("Authorization: $authorization\r\n")
                append("User-Agent: $USER_AGENT\r\n")
                if (method == "PROPFIND") {
                    append("Depth: 0\r\nContent-Type: application/xml; charset=utf-8\r\n")
                    append("Content-Length: ${PROPFIND_BODY.size}\r\n")
                } else {
                    append("Content-Length: 0\r\n")
                }
                append("Connection: close\r\n\r\n")
            }
            tls.outputStream.apply {
                write(headers.toByteArray(Charsets.US_ASCII))
                if (method == "PROPFIND") write(PROPFIND_BODY)
                flush()
            }
            val input = tls.inputStream.buffered()
            val line = StringBuilder()
            while (line.length < 1024) {
                val next = input.read()
                if (next == -1 || next == 10) break
                line.append(next.toChar())
            }
            if (!line.startsWith("HTTP/1.")) throw IOException()
            return line.toString().split(' ').getOrNull(1)?.trim()?.toIntOrNull() ?: throw IOException()
        }
    }
}
