package com.zhaizonghe.suibi.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

enum class Seed { PURPLE, BLUE, TEAL, ORANGE, PINK, DYNAMIC }
enum class Night { SYSTEM, LIGHT, DARK }
enum class Style { CARD, MINIMAL, PAPER }

data class Settings(
    val seed: Seed = Seed.PURPLE,
    val night: Night = Night.SYSTEM,
    val style: Style = Style.CARD,
)

private val Context.settingsStore by preferencesDataStore("appearance")

class SettingsRepository(context: Context) {
    private val store = context.settingsStore
    private val color = stringPreferencesKey("seed")
    private val night = stringPreferencesKey("night")
    private val style = stringPreferencesKey("style")

    val settings = store.data.catch {
        if (it is IOException) emit(emptyPreferences()) else throw it
    }.map { values ->
        Settings(
            Seed.entries.find { it.name == values[color] } ?: Seed.PURPLE,
            Night.entries.find { it.name == values[night] } ?: Night.SYSTEM,
            Style.entries.find { it.name == values[style] } ?: Style.CARD,
        )
    }

    suspend fun save(value: Settings) {
        store.edit {
            it[color] = value.seed.name
            it[night] = value.night.name
            it[style] = value.style.name
        }
    }
}
