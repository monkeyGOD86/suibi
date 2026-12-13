package com.zhaizonghe.suibi.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import com.zhaizonghe.suibi.data.NoteEntity
import com.zhaizonghe.suibi.util.Sky
import com.zhaizonghe.suibi.util.condition
import java.util.Locale

fun NoteEntity.weatherIcon() = when (condition(weatherCode ?: -1).sky) {
    Sky.SUN -> Icons.Outlined.WbSunny
    Sky.PARTLY_CLOUDY -> Icons.Outlined.WbCloudy
    Sky.CLOUDS -> Icons.Outlined.Cloud
    Sky.FOG -> Icons.Outlined.BlurOn
    Sky.RAIN -> Icons.Outlined.Umbrella
    Sky.SNOW -> Icons.Outlined.AcUnit
    Sky.STORM -> Icons.Outlined.FlashOn
    Sky.UNKNOWN -> Icons.Outlined.HelpOutline
}

fun NoteEntity.place() = placeName?.takeIf { it.isNotBlank() }
    ?: if (latitude != null && longitude != null) String.format(Locale.CHINA, "%.5f, %.5f", latitude, longitude)
    else null

fun NoteEntity.weather(full: Boolean = false) = listOfNotNull(
    weatherText, temperatureC?.let { "${it}°C" },
    if (full) humidity?.let { "湿度 $it%" } else null,
    if (full) windSpeed?.let { "风速 $it 千米/小时" } else null,
).joinToString("  ")
