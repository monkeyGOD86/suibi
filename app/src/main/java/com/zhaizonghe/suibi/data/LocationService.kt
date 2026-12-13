package com.zhaizonghe.suibi.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.*
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.SystemClock
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlinx.coroutines.*

data class Place(val latitude: Double, val longitude: Double, val name: String)

class LocationService(private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)
    private val legacyGeocoder by lazy { Executors.newSingleThreadExecutor() }

    private fun granted(permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    fun authorized() = granted(Manifest.permission.ACCESS_COARSE_LOCATION) ||
        granted(Manifest.permission.ACCESS_FINE_LOCATION)

    @SuppressLint("MissingPermission")
    suspend fun current(): Place? = withContext(Dispatchers.IO) {
        val service = manager ?: return@withContext null
        if (!authorized()) return@withContext null
        val providers = service.getProviders(true).filter {
            it == LocationManager.NETWORK_PROVIDER ||
                (it == LocationManager.GPS_PROVIDER && granted(Manifest.permission.ACCESS_FINE_LOCATION)) ||
                (Build.VERSION.SDK_INT >= 31 && it == LocationManager.FUSED_PROVIDER)
        }
        if (providers.isEmpty()) return@withContext null
        val fix = withTimeoutOrNull(12_000) {
            awaitFix(service, providers)
        } ?: providers.mapNotNull { runCatching { service.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.elapsedRealtimeNanos }
            ?.takeIf { SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos in 0L..120_000_000_000L }
            ?: return@withContext null

        val name = withTimeoutOrNull(4_000) { address(fix) }
            ?.takeIf { it.isNotBlank() }
            ?: String.format(Locale.CHINA, "%.5f, %.5f", fix.latitude, fix.longitude)
        Place(fix.latitude, fix.longitude, name)
    }

    @SuppressLint("MissingPermission")
    private suspend fun awaitFix(service: LocationManager, providers: List<String>): Location? =
        suspendCancellableCoroutine { continuation ->
            // 回调统一到主线程，首个结果或取消时立即注销所有来源。
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    runCatching { service.removeUpdates(this) }
                    if (continuation.isActive) continuation.resume(location)
                }
                override fun onProviderEnabled(provider: String) = Unit
                override fun onProviderDisabled(provider: String) = Unit
                @Deprecated("旧系统回调")
                override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            }
            continuation.invokeOnCancellation { runCatching { service.removeUpdates(listener) } }
            var registered = false
            for (provider in providers) {
                if (!continuation.isActive) break
                // 权限和定位开关可能在枚举与注册之间改变，仍然尝试其他来源。
                try {
                    service.requestLocationUpdates(provider, 0L, 0f, listener, Looper.getMainLooper())
                    registered = true
                } catch (_: RuntimeException) {
                    continue
                }
            }
            if (!registered) continuation.resume(null)
            if (!continuation.isActive) runCatching { service.removeUpdates(listener) }
        }

    @Suppress("DEPRECATION")
    private suspend fun address(fix: Location): String? = suspendCancellableCoroutine { result ->
        fun finish(addresses: List<Address>?) {
            val address = addresses?.firstOrNull()
            val name = address?.let {
                listOfNotNull(it.locality, it.subLocality, it.thoroughfare)
                    .distinct().joinToString(" ").ifBlank { it.getAddressLine(0).orEmpty() }
            }
            if (result.isActive) result.resume(name)
        }
        try {
            val geocoder = Geocoder(context, Locale.CHINA)
            if (Build.VERSION.SDK_INT >= 33) {
                geocoder.getFromLocation(fix.latitude, fix.longitude, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) = finish(addresses)
                    override fun onError(errorMessage: String?) = finish(null)
                })
            } else {
                legacyGeocoder.execute {
                    if (result.isActive) finish(runCatching {
                        geocoder.getFromLocation(fix.latitude, fix.longitude, 1)
                    }.getOrNull())
                }
            }
        } catch (_: Exception) {
            finish(null)
        }
    }
}
