package com.zhaizonghe.suibi.util

import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherCodeTest {
    @Test
    fun mapsClearAndCloudySkies() {
        assertEquals(Condition("晴", Sky.SUN), condition(0))
        assertEquals("多云", condition(2).text)
        assertEquals(Sky.CLOUDS, condition(3).sky)
        assertEquals(Sky.FOG, condition(48).sky)
    }

    @Test
    fun mapsPrecipitationAndStorms() {
        assertEquals("小雨", condition(61).text)
        assertEquals("冻雨", condition(67).text)
        assertEquals("大雪", condition(75).text)
        assertEquals(Sky.RAIN, condition(82).sky)
        assertEquals(Sky.SNOW, condition(86).sky)
        assertEquals(Condition("雷暴伴冰雹", Sky.STORM), condition(99))
    }

    @Test
    fun unknownCodesHaveFallback() {
        assertEquals(Sky.UNKNOWN, condition(-1).sky)
        assertEquals("未知天气", condition(100).text)
    }
}
