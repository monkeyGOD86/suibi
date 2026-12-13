package com.zhaizonghe.suibi.util

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val fullDate = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm", Locale.CHINA)
private val fileDate = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm", Locale.ROOT)

fun formatDate(time: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    Instant.ofEpochMilli(time).atZone(zone).format(fullDate)

fun backupName(now: Long = System.currentTimeMillis()): String =
    "suibi-backup-${Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).format(fileDate)}.zip"

fun relativeTime(time: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): String {
    val minutes = (now - time).coerceAtLeast(0) / 60_000
    return when {
        minutes < 1 -> "刚刚"
        minutes < 60 -> "${minutes}分钟前"
        minutes < 1440 -> "${minutes / 60}小时前"
        minutes < 7 * 1440 -> "${minutes / 1440}天前"
        else -> formatDate(time, zone)
    }
}
