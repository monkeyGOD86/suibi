package com.zhaizonghe.suibi.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class NoteRepository(private val context: Context, private val dao: NoteDao) {
    private val images = Images(context)
    private val archive = BackupArchive(context, images)
    private val mutex = Mutex()
    private var cleaned = false
    private var generation = 0L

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

    suspend fun save(note: NoteEntity): NoteEntity = serialized {
        require(!note.isBlankNote() && note.fitsRow())
        if (note.id == 0L) note.copy(id = dao.insert(note))
        else {
            check(dao.update(note) == 1)
            note
        }
    }

    suspend fun togglePin(id: Long) = serialized { dao.togglePin(id) }

    data class Deleted(val note: NoteEntity, val generation: Long)

    suspend fun delete(id: Long): Deleted? = serialized {
        val note = dao.find(id) ?: return@serialized null
        check(dao.delete(id) == 1)
        Deleted(note, generation)
    }

    suspend fun undo(deleted: Deleted): Boolean = serialized {
        if (deleted.generation != generation) return@serialized false
        dao.insert(deleted.note)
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
            dao.restore(staged, overwrite)
            if (overwrite) generation++
        } catch (e: kotlinx.coroutines.CancellationException) {
            // 事务可能已提交。下一次进程启动时根据实际引用回收。
            throw e
        } catch (e: Exception) {
            staged.flatMap { it.imageNames }.forEach { images.file(it).delete() }
            throw e
        }
    }
}
