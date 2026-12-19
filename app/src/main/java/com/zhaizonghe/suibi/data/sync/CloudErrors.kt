package com.zhaizonghe.suibi.data.sync

import android.content.Context
import com.zhaizonghe.suibi.R
import java.io.IOException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLException

internal fun Context.cloudError(error: Exception): String {
    val id = when (error) {
        is DavError -> when (error.status) {
            401 -> R.string.cloud_unauthorized
            403 -> R.string.cloud_forbidden
            404, 409 -> R.string.cloud_not_found
            412 -> R.string.cloud_changed
            413 -> R.string.cloud_too_large
            507 -> R.string.cloud_storage
            429 -> R.string.cloud_rate
            in 300..399 -> R.string.cloud_redirect
            else -> return getString(R.string.cloud_http_error, error.status)
        }
        is MissingVersion -> R.string.cloud_no_version
        is InvalidBackup -> R.string.cloud_invalid
        is SocketTimeoutException -> R.string.cloud_timeout
        is SSLException -> R.string.cloud_tls
        is IOException -> R.string.cloud_network
        else -> R.string.cloud_local_error
    }
    return getString(id)
}
