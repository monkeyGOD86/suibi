package com.zhaizonghe.suibi.data

import android.content.Context
import android.net.Uri
import com.zhaizonghe.suibi.data.sync.SyncRecord
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class NoteRepository(
    private val context: Context,
    private val dao: NoteDao,
    private val settings: SettingsRepository,
) {
    private val images = Images(context)
    private val archive = BackupArchive(context, images)
    private val mutex = Mutex()
    private var cleaned = false
    private var generation = 0L
    private val revision = MutableStateFlow(0L)
    val localChanges = revision.asStateFlow()

    val notes = dao.observe()

    suspend fun cleanUnusedImages() = serialized { Unit }
    fun image(name: String) = images.file(name)

    private suspend fun <T> serialized(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        mutex.withLock {
            // 只在进程首次使用时回收。撤销窗口、未保存草稿和待确认备份中的图片仍可用。
            if (!cleaned) {
                images.cleanUnused(dao.snapshot().flatMap { it.imageNames }.toSet())
                cleaned = true
            }
            block()
        }
    }

    // 在写入 Room 前先持久化标记。进程意外中断时，优先保护尚未上传的内容。
    private suspend fun <T> localChange(write: suspend () -> T): T = withContext(NonCancellable) {
        settings.markDirty()
        write().also { revision.value++ }
    }

    suspend fun save(note: NoteEntity): NoteEntity = serialized {
        require(!note.isBlankNote() && note.fitsRow())
        localChange {
            if (note.id == 0L) note.copy(id = dao.insert(note))
            else {
                check(dao.update(note) == 1)
                note
            }
        }
    }

    suspend fun togglePin(id: Long) = serialized { localChange { dao.togglePin(id) } }

    data class Deleted(val note: NoteEntity, val generation: Long)

    suspend fun delete(id: Long): Deleted? = serialized {
        val note = dao.find(id) ?: return@serialized null
        localChange { check(dao.delete(id) == 1) }
        Deleted(note, generation)
    }

    suspend fun undo(deleted: Deleted): Boolean = serialized {
        if (deleted.generation != generation) return@serialized false
        localChange { dao.insert(deleted.note) }
        true
    }

    suspend fun cameraUri() = serialized { images.cameraUri() }

    suspend fun addImages(uris: List<Uri>, camera: Boolean): List<String> = serialized {
        uris.mapNotNull { uri ->
            try {
                images.read(uri)
            } catch (_: Exception) {
                null
            } finally {
                if (camera) runCatching { context.contentResolver.delete(uri, null, null) }
            }
        }
    }

    suspend fun export(uri: Uri) = serialized { archive.export(uri, dao.snapshot()) }
    suspend fun prepareImport(uri: Uri) = serialized { archive.prepare(uri) }

    suspend fun discardImport(staged: List<NoteEntity>) = serialized {
        staged.flatMap { it.imageNames }.forEach { images.file(it).delete() }
    }

    suspend fun restore(staged: List<NoteEntity>, overwrite: Boolean) = serialized {
        try {
            localChange { dao.restore(staged, overwrite) }
            if (overwrite) generation++
        } catch (e: kotlinx.coroutines.CancellationException) {
            // 事务可能已提交。下一次进程启动时根据实际引用回收。
            throw e
        } catch (e: Exception) {
            staged.flatMap { it.imageNames }.forEach { images.file(it).delete() }
            throw e
        }
    }

    internal data class Snapshot(val notes: List<NoteEntity>, val revision: Long, val record: SyncRecord)

    internal suspend fun snapshot(key: String) = serialized {
        val notes = dao.snapshot()
        Snapshot(notes, revision.value, settings.syncRecords.first().forAccount(key, notes.isNotEmpty()))
    }

    // 图片文件写入后不再修改，快照打包和网络请求不占用库锁。
    internal suspend fun writeSnapshot(snapshot: Snapshot, file: File) = withContext(Dispatchers.IO) {
        archive.write(snapshot.notes) { file.outputStream() }
    }

    internal suspend fun stageCloud(file: File) = withContext(Dispatchers.IO) { archive.prepare(file) }

    internal suspend fun finishSync(
        expected: Long, key: String, version: String, message: String,
        replacement: List<NoteEntity>? = null,
    ): Boolean = serialized {
        val changed = revision.value != expected
        if (replacement != null && changed) return@serialized false
        withContext(NonCancellable) {
            if (replacement != null) {
                dao.restore(replacement, overwrite = true)
                generation++
            }
            settings.syncSucceeded(key, version, message, stillDirty = changed)
        }
        true
    }
}
