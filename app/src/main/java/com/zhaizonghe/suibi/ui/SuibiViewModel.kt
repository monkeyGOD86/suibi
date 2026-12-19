package com.zhaizonghe.suibi.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zhaizonghe.suibi.R
import com.zhaizonghe.suibi.SuibiApplication
import com.zhaizonghe.suibi.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*

enum class Transfer { EXPORT, CHECK, IMPORT }

data class UiState(
    val notes: List<NoteEntity> = emptyList(),
    val loading: Boolean = true,
    val settings: Settings = Settings(),
    val settingsOpen: Boolean = false,
    val query: String = "",
    val transfer: Transfer? = null,
    val importCount: Int? = null,
)

data class Notice(val message: Int, val deleted: NoteRepository.Deleted? = null, val count: Int? = null)

class SuibiViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as SuibiApplication).container
    private val repository = container.notes
    private val mutable = MutableStateFlow(UiState())
    val state = mutable.asStateFlow()
    private val messages = Channel<Notice>(Channel.UNLIMITED)
    val notices = messages.receiveAsFlow()
    private var staged: List<NoteEntity>? = null
    val editor = EditorController(container, viewModelScope, ::notifyUser, ::onDeleted)
    val cloud = container.cloud

    init {
        viewModelScope.launch {
            try {
                editor.state.map { it != null }.distinctUntilChanged().collect { cloud.editing = it }
            } finally {
                cloud.editing = false
            }
        }
        perform(R.string.database_error) { repository.cleanUnusedImages() }
        viewModelScope.launch {
            repository.notes.catch {
                notifyUser(R.string.database_error)
                mutable.update { it.copy(loading = false) }
            }.collect { notes -> mutable.update { it.copy(notes = notes, loading = false) } }
        }
        viewModelScope.launch {
            container.settings.settings.catch { notifyUser(R.string.settings_error) }
                .collect { settings -> mutable.update { it.copy(settings = settings) } }
        }
    }

    fun image(name: String) = repository.image(name)
    fun search(value: String) = mutable.update { it.copy(query = value) }
    fun showSettings(open: Boolean) = mutable.update { it.copy(settingsOpen = open) }
    fun notifyUser(message: Int) { messages.trySend(Notice(message)) }

    private fun onDeleted(deleted: NoteRepository.Deleted) {
        messages.trySend(Notice(R.string.deleted, deleted))
    }

    private fun perform(error: Int, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notifyUser(error)
            }
        }
    }

    fun changeSettings(settings: Settings) = perform(R.string.settings_error) {
        container.settings.save(settings)
    }

    fun pin(id: Long) = perform(R.string.database_error) { repository.togglePin(id) }

    fun delete(id: Long) = perform(R.string.database_error) {
        repository.delete(id)?.let(::onDeleted)
    }

    fun undo(deleted: NoteRepository.Deleted) = perform(R.string.database_error) {
        if (!repository.undo(deleted)) notifyUser(R.string.undo_expired)
    }

    private fun transfer(type: Transfer, error: Int, block: suspend () -> Unit) {
        if (state.value.transfer != null) return
        if (cloud.state.value.busy) return notifyUser(R.string.cloud_busy)
        cloud.localTransfer.value = true
        mutable.update { it.copy(transfer = type) }
        perform(error) {
            try {
                block()
            } finally {
                mutable.update { it.copy(transfer = null) }
                cloud.localTransfer.value = staged != null
            }
        }
    }

    fun export(uri: Uri) = transfer(Transfer.EXPORT, R.string.export_error) {
        repository.export(uri)
        notifyUser(R.string.export_success)
    }

    fun checkImport(uri: Uri) = transfer(Transfer.CHECK, R.string.archive_error) {
        val notes = repository.prepareImport(uri)
        staged = notes
        mutable.update { it.copy(importCount = notes.size) }
    }

    fun finishImport(overwrite: Boolean?) {
        val notes = staged ?: return
        staged = null
        mutable.update { it.copy(importCount = null) }
        if (overwrite == null) {
            cloud.localTransfer.value = false
            perform(R.string.import_error) { repository.discardImport(notes) }
            return
        }
        transfer(Transfer.IMPORT, R.string.import_error) {
            repository.restore(notes, overwrite)
            mutable.update { it.copy(query = "") }
            messages.trySend(Notice(R.string.import_success, count = notes.size))
        }
    }

    override fun onCleared() {
        cloud.localTransfer.value = false
        super.onCleared()
    }
}
