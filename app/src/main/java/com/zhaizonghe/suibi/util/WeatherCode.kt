package com.zhaizonghe.suibi.util

enum class Sky { SUN, PARTLY_CLOUDY, CLOUDS, FOG, RAIN, SNOW, STORM, UNKNOWN }

data class Condition(val text: String, val sky: Sky)

fun condition(code: Int): Condition = when (code) {
    0 -> Condition("晴", Sky.SUN)
    1 -> Condition("大部晴朗", Sky.PARTLY_CLOUDY)
    2 -> Condition("多云", Sky.PARTLY_CLOUDY)
    3 -> Condition("阴", Sky.CLOUDS)
    45, 48 -> Condition(if (code == 45) "雾" else "雾凇", Sky.FOG)
    51, 53, 55 -> Condition("毛毛雨", Sky.RAIN)
    56, 57 -> Condition("冻毛毛雨", Sky.RAIN)
    61 -> Condition("小雨", Sky.RAIN)
    63 -> Condition("中雨", Sky.RAIN)
    65 -> Condition("大雨", Sky.RAIN)
    66, 67 -> Condition("冻雨", Sky.RAIN)
    71 -> Condition("小雪", Sky.SNOW)
    73 -> Condition("中雪", Sky.SNOW)
    75 -> Condition("大雪", Sky.SNOW)
    77 -> Condition("米雪", Sky.SNOW)
    80, 81, 82 -> Condition(if (code == 82) "强阵雨" else "阵雨", Sky.RAIN)
    85, 86 -> Condition("阵雪", Sky.SNOW)
    95 -> Condition("雷暴", Sky.STORM)
    96, 99 -> Condition("雷暴伴冰雹", Sky.STORM)
    else -> Condition("未知天气", Sky.UNKNOWN)
}
