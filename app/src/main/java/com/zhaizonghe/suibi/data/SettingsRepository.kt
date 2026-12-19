package com.zhaizonghe.suibi.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.zhaizonghe.suibi.data.sync.*
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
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
    }.distinctUntilChanged()

    suspend fun save(value: Settings) {
        store.edit {
            it[color] = value.seed.name
            it[night] = value.night.name
            it[style] = value.style.name
        }
    }

    private val server = stringPreferencesKey("dav.server")
    private val account = stringPreferencesKey("dav.account")
    private val password = stringPreferencesKey("dav.secret")
    private val automatic = booleanPreferencesKey("dav.automatic")
    private val identity = stringPreferencesKey("dav.identity")
    private val version = stringPreferencesKey("dav.version")
    private val success = longPreferencesKey("dav.lastSuccess")
    private val result = stringPreferencesKey("dav.result")
    private val dirty = booleanPreferencesKey("dav.dirty")

    suspend fun loadDav(): DavConfig = withContext(Dispatchers.IO) {
        val values = store.data.first()
        DavConfig(
            values[server] ?: DEFAULT_DAV_SERVER, values[account].orEmpty(),
            values[password]?.let(LocalPassword::decrypt).orEmpty(), values[automatic] ?: false
        )
    }

    suspend fun saveDav(config: DavConfig) = withContext(Dispatchers.IO) {
        val secret = config.password.takeIf { it.isNotEmpty() }?.let(LocalPassword::encrypt)
        store.edit {
            it[server] = config.server
            it[account] = config.account
            it[automatic] = config.automatic
            if (secret == null) it.remove(password) else it[password] = secret
        }
        Unit
    }

    val syncRecords = store.data.map {
        SyncRecord(it[identity].orEmpty(), it[version], it[success] ?: 0L,
            it[result].orEmpty(), it[dirty] ?: false)
    }.distinctUntilChanged()

    suspend fun markDirty() {
        store.edit { it[dirty] = true }
    }

    suspend fun syncSucceeded(key: String, tag: String, message: String, stillDirty: Boolean) {
        store.edit {
            it[identity] = key
            it[version] = tag
            it[success] = System.currentTimeMillis()
            it[result] = message
            it[dirty] = stillDirty
        }
    }

    suspend fun syncStatus(key: String, message: String) {
        store.edit {
            if (it[identity] != key) {
                it[identity] = key
                it.remove(version)
                it.remove(success)
            }
            it[result] = message
        }
    }
}
