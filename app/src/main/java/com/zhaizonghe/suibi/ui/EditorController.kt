package com.zhaizonghe.suibi.ui

import android.net.Uri
import com.zhaizonghe.suibi.AppContainer
import com.zhaizonghe.suibi.R
import com.zhaizonghe.suibi.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class EditorState(
    val note: NoteEntity,
    val dirty: Boolean = false,
    val locating: Boolean = false,
    val fetching: Boolean = false,
    val copying: Boolean = false,
    val closing: Boolean = false,
    val confirmDelete: Boolean = false,
)

class EditorController(
    private val container: AppContainer,
    private val scope: CoroutineScope,
    private val notify: (Int) -> Unit,
    private val deleted: (NoteRepository.Deleted) -> Unit,
) {
    private val repository = container.notes
    private val mutable = MutableStateFlow<EditorState?>(null)
    val state = mutable.asStateFlow()
    private val saveLock = Mutex()
    private var saved: NoteEntity? = null
    private var debounce: Job? = null
    private var locationJob: Job? = null
    private var weatherJob: Job? = null

    fun open(note: NoteEntity? = null) {
        if (state.value != null || container.cloud.state.value.applying) return
        saved = note
        mutable.value = EditorState(note ?: NoteEntity(title = ""))
        if (note == null && authorized()) locate(auto = true)
    }

    private fun update(block: (EditorState) -> EditorState) = mutable.update { it?.let(block) }

    private fun edit(change: (NoteEntity) -> NoteEntity) {
        val editor = state.value ?: return
        if (editor.closing) return
        val next = change(editor.note)
        if (next == editor.note) return
        update { it.copy(note = next, dirty = next != saved) }
        debounce?.cancel()
        debounce = scope.launch {
            delay(800)
            flush()
        }
    }

    fun title(value: String) = edit { it.copy(title = value) }
    fun body(value: String) = edit { it.copy(body = value) }
    fun remove(name: String) = edit { it.copy(imageNames = it.imageNames - name) }

    // 等待防抖与实际写库分离。输入新字符只取消计时，不中断正在分配 ID 的插入。
    fun flush() {
        if (state.value?.dirty == true) scope.launch { persist() }
    }

    private suspend fun persist(): Boolean = saveLock.withLock {
        val note = state.value?.note ?: return@withLock true
        if (note == saved || note.isBlankNote()) return@withLock true
        try {
            val stored = repository.save(note.copy(updatedAt = System.currentTimeMillis()))
            saved = stored
            update {
                val current = it.note.copy(id = stored.id, updatedAt = stored.updatedAt)
                it.copy(note = current, dirty = current != stored)
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            notify(R.string.save_error)
            false
        }
    }

    fun exit() {
        val editor = state.value ?: return
        if (editor.closing) return
        if (editor.copying) return notify(R.string.copying)
        debounce?.cancel()
        stopRequests()
        update { it.copy(closing = true) }
        scope.launch {
            if (!persist()) {
                update { it.copy(closing = false) }
            } else if (state.value?.note?.isBlankNote() == true && saved != null) {
                update { it.copy(closing = false, confirmDelete = true) }
            } else {
                mutable.value = null
                saved = null
            }
        }
    }

    fun resolveEmpty(remove: Boolean) {
        val previous = saved ?: return
        update { it.copy(confirmDelete = false) }
        if (!remove) {
            mutable.value = EditorState(previous)
            return
        }
        update { it.copy(closing = true) }
        scope.launch {
            try {
                repository.delete(previous.id)?.let(deleted)
                mutable.value = null
                saved = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                update { it.copy(closing = false) }
                notify(R.string.database_error)
            }
        }
    }

    suspend fun cameraUri(): Uri? = try {
        repository.cameraUri()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        notify(R.string.camera_error)
        null
    }

    fun attach(uris: List<Uri>, camera: Boolean = false) {
        if (uris.isEmpty() || state.value?.closing != false) return
        update { it.copy(copying = true) }
        scope.launch {
            try {
                val names = repository.addImages(uris.distinct(), camera)
                edit { it.copy(imageNames = it.imageNames + names) }
                if (names.size < uris.distinct().size) notify(R.string.image_error)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notify(R.string.image_error)
            } finally {
                update { it.copy(copying = false) }
            }
        }
    }

    fun authorized() = container.location.authorized()

    private fun stopRequests() {
        locationJob?.cancel()
        weatherJob?.cancel()
        update { it.copy(locating = false, fetching = false) }
    }

    private fun NoteEntity.withoutWeather() = copy(
        weatherCode = null, weatherText = null, temperatureC = null, humidity = null, windSpeed = null
    )

    fun clearPlace() {
        stopRequests()
        edit { it.withoutWeather().copy(latitude = null, longitude = null, placeName = null) }
    }

    fun locate(auto: Boolean = false) {
        stopRequests()
        update { it.copy(locating = true) }
        locationJob = scope.launch {
            val place = try {
                container.location.current()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            ensureActive()
            update { it.copy(locating = false) }
            if (place == null) {
                notify(R.string.location_error)
                return@launch
            }
            edit {
                val base = if (it.latitude == place.latitude && it.longitude == place.longitude) it
                    else it.withoutWeather()
                base.copy(latitude = place.latitude, longitude = place.longitude, placeName = place.name)
            }
            if (auto) weather()
        }
    }

    fun weather() {
        val note = state.value?.note ?: return
        val lat = note.latitude ?: return notify(R.string.location_first)
        val lon = note.longitude ?: return notify(R.string.location_first)
        weatherJob?.cancel()
        update { it.copy(fetching = true) }
        weatherJob = scope.launch {
            val weather = try {
                container.weather.current(lat, lon)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            ensureActive()
            update { it.copy(fetching = false) }
            if (weather == null) {
                notify(R.string.weather_error)
                return@launch
            }
            edit {
                it.copy(weatherCode = weather.code, weatherText = weather.description,
                    temperatureC = weather.temperature, humidity = weather.humidity, windSpeed = weather.wind)
            }
        }
    }
}
