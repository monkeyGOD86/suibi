package com.zhaizonghe.suibi.data.sync

import java.net.URI
import java.util.Locale

const val DEFAULT_DAV_SERVER = "https://dav.jianguoyun.com/dav/"

data class DavConfig(
    val server: String = DEFAULT_DAV_SERVER,
    val account: String = "",
    val password: String = "",
    val automatic: Boolean = false,
) {
    val validCredentials get() = account.isNotBlank() && ':' !in account && password.isNotBlank()
    fun identity() = DavPaths.from(server).base + "\n" + account.trim()

    override fun toString() = "DavConfig(automatic=$automatic)"
}

class DavPaths private constructor(val base: String) {
    val directory = base + "suibi/"
    val backup = directory + "suibi-backup.zip"
    // 目录无法创建时（坚果云 MKCOL 可能回 403/409）的回退位置。
    val rootBackup = base + "suibi-backup.zip"

    companion object {
        fun from(address: String): DavPaths {
            val uri = URI.create(address.trim().replace(" ", "%20"))
            require(uri.scheme.equals("https", true) && !uri.host.isNullOrBlank())
            require(uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null)
            require(uri.port == -1 || uri.port in 1..65535)
            require(uri.path.split('/').none { it == ".." || it == "." })
            require(uri.path.none { it.isISOControl() || it == '\\' })
            val host = uri.host.lowercase(Locale.ROOT)
            val port = if (uri.port == -1 || uri.port == 443) "" else ":${uri.port}"
            val path = uri.rawPath.trimEnd('/')
            return DavPaths(URI.create("https://$host$port$path/").toASCIIString())
        }
    }
}

enum class SyncAction { UPLOAD, DOWNLOAD, CURRENT, CONFLICT }

fun decideSync(previous: String?, remote: String?, dirty: Boolean): SyncAction = when {
    remote == null -> SyncAction.UPLOAD
    remote == previous -> if (dirty) SyncAction.UPLOAD else SyncAction.CURRENT
    dirty -> SyncAction.CONFLICT
    else -> SyncAction.DOWNLOAD
}

data class SyncRecord(
    val identity: String = "",
    val version: String? = null,
    val lastSuccess: Long = 0,
    val result: String = "",
    val dirty: Boolean = false,
) {
    // 新安装或切换服务器时，保护本机已有数据，空库可直接拉取。
    fun forAccount(key: String, hasNotes: Boolean): SyncRecord {
        val base = if (identity == key) this else SyncRecord(dirty = dirty)
        return base.copy(dirty = base.dirty || (base.version == null && hasNotes))
    }
}
