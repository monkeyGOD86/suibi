package com.zhaizonghe.suibi.util

import java.time.Instant
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Test

class NoteTimeTest {
    private val now = Instant.parse("2026-01-02T19:04:00Z").toEpochMilli()
    private val minute = 60_000L

    @Test
    fun formatsLocalDateAcrossMidnight() {
        assertEquals("2026年1月3日 03:04", formatDate(now, ZoneOffset.ofHours(8)))
        assertEquals("2026年1月2日 19:04", formatDate(now, ZoneOffset.UTC))
    }

    @Test
    fun handlesClockSkewAndMinuteBoundary() {
        assertEquals("刚刚", relativeTime(now + minute, now))
        assertEquals("刚刚", relativeTime(now - minute + 1, now))
        assertEquals("1分钟前", relativeTime(now - minute, now))
        assertEquals("59分钟前", relativeTime(now - 59 * minute, now))
    }

    @Test
    fun changesUnitsAndFallsBackToDate() {
        assertEquals("1小时前", relativeTime(now - 60 * minute, now))
        assertEquals("3小时前", relativeTime(now - 180 * minute, now))
        assertEquals("1天前", relativeTime(now - 1440 * minute, now))
        assertEquals("2025年12月26日 19:04", relativeTime(now - 7 * 1440 * minute, now, ZoneOffset.UTC))
    }
}
