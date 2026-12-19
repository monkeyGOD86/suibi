package com.zhaizonghe.suibi.data.sync

import android.content.Context
import com.zhaizonghe.suibi.R
import com.zhaizonghe.suibi.data.NoteRepository
import com.zhaizonghe.suibi.data.SettingsRepository
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class Conflict(val version: String, val revision: Long)
data class CloudState(
    val config: DavConfig = DavConfig(),
    val record: SyncRecord = SyncRecord(),
    val ready: Boolean = false,
    val progress: String? = null,
    val feedback: String? = null,
    val conflict: Conflict? = null,
    val applying: Boolean = false,
) {
    val busy get() = progress != null || conflict != null
}

// 进程内只有一个同步任务，切换页面或关闭 Activity 不会中断上传。
class CloudSync(
    private val context: Context,
    private val notes: NoteRepository,
    private val settings: SettingsRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutable = MutableStateFlow(CloudState())
    val state = mutable.asStateFlow()
    private val configLock = Mutex()
    internal val localTransfer = MutableStateFlow(false)
    private var scheduled: Job? = null
    private var persisted: DavConfig? = null
    private var retryAfterEdit = false
    var editing = false
        set(value) {
            field = value
            if (!value && retryAfterEdit) {
                retryAfterEdit = false
                scheduleAutomatic()
            }
        }

    init {
        scope.launch {
            settings.syncRecords.catch { feedback(R.string.cloud_settings_error) }
                .collect { record -> mutable.update { it.copy(record = record) } }
        }
        scope.launch {
            val config = try {
                settings.loadDav().also { persisted = it }
            } catch (_: Exception) {
                feedback(R.string.cloud_secret_error)
                DavConfig()
            }
            mutable.update { it.copy(ready = true, config = config) }
            if (config.automatic) scheduleAutomatic()
        }
        scope.launch {
            notes.localChanges.filter { it > 0 }.collect {
                if (state.value.config.automatic) scheduleAutomatic(afterChange = true)
            }
        }
    }

    // 防抖只取消尚未启动的任务。网络传输独立进行，备份导入确认期间先等待。
    private fun scheduleAutomatic(afterChange: Boolean = false) {
        scheduled?.cancel()
        scheduled = scope.launch {
            if (afterChange) delay(10_000)
            val current = combine(state, localTransfer) { value, transfer ->
                value.takeIf { it.ready && !it.busy && !transfer }
            }.filterNotNull().first()
            if (current.config.automatic && (!afterChange || current.record.dirty)) runSync(manual = false)
        }
    }

    private fun feedback(id: Int) = mutable.update { it.copy(feedback = context.getString(id)) }
    private fun progress(id: Int) = mutable.update { it.copy(progress = context.getString(id)) }

    private suspend fun persist(config: DavConfig) = configLock.withLock {
        if (persisted != config && state.value.config == config) {
            settings.saveDav(config)
            persisted = config
        }
    }

    fun configure(value: DavConfig) {
        val current = state.value
        if (!current.ready || current.busy) return
        val old = current.config
        // 切换目的地时不把原密码或自动上传授权带到新服务器。
        val next = when {
            value.server != old.server -> value.copy(password = "", automatic = false)
            value.account != old.account || value.password != old.password -> value.copy(automatic = false)
            else -> value
        }
        if (next.automatic && !valid(next)) return
        mutable.update { it.copy(config = next, feedback = null) }
        scope.launch {
            try {
                persist(next)
                if (next.automatic && !old.automatic && state.value.config == next) scheduleAutomatic()
            } catch (_: Exception) {
                feedback(R.string.cloud_settings_error)
            }
        }
    }

    private fun valid(config: DavConfig): Boolean {
        if (runCatching { config.identity() }.isFailure) {
            feedback(R.string.cloud_address_error)
            return false
        }
        if (!config.validCredentials) {
            feedback(R.string.cloud_credentials_error)
            return false
        }
        return true
    }

    fun test() = runSync(testOnly = true)
    fun sync() = runSync()

    fun resolve(choice: SyncAction?) {
        val conflict = state.value.conflict ?: return
        mutable.update { it.copy(conflict = null) }
        if (choice == null) {
            feedback(R.string.cloud_cancelled)
        } else {
            runSync(decision = conflict to choice)
        }
    }

    private fun runSync(
        manual: Boolean = true, testOnly: Boolean = false, decision: Pair<Conflict, SyncAction>? = null
    ) {
        val current = state.value
        val config = current.config
        if (!current.ready || current.busy || localTransfer.value || !valid(config)) return
        mutable.update { it.copy(progress = context.getString(
            if (testOnly) R.string.cloud_testing else R.string.cloud_checking
        ), feedback = null) }
        scope.launch {
            try {
                persist(config)
                val client = DavClient(config)
                if (testOnly) {
                    client.test()
                    feedback(R.string.cloud_connected)
                } else {
                    synchronize(client, config.identity(), manual, decision)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = context.cloudError(e)
                mutable.update { it.copy(feedback = message) }
                if (!testOnly) runCatching { settings.syncStatus(config.identity(), message) }
            } finally {
                mutable.update { it.copy(progress = null, applying = false) }
            }
        }
    }

    private suspend fun synchronize(
        client: DavClient, key: String, manual: Boolean, decision: Pair<Conflict, SyncAction>?
    ) {
        val remote = client.stat()
        val snapshot = notes.snapshot(key)
        val record = snapshot.record
        val action = if (decision != null) {
            // 冲突弹窗打开期间，另一台设备或本机仍可能发生修改。
            if (decision.first.version != remote?.version || decision.first.revision != snapshot.revision) {
                throw DavError(412)
            }
            decision.second
        } else decideSync(record.version, remote?.version, record.dirty)

        when (action) {
            SyncAction.CONFLICT -> {
                settings.syncStatus(key, context.getString(R.string.cloud_conflict_status))
                if (manual) mutable.update { it.copy(conflict = Conflict(checkNotNull(remote).version, snapshot.revision)) }
            }
            SyncAction.CURRENT -> {
                notes.finishSync(snapshot.revision, key, checkNotNull(remote).version, context.getString(R.string.cloud_latest))
            }
            SyncAction.UPLOAD -> withTempZip { file ->
                progress(R.string.cloud_packing)
                notes.writeSnapshot(snapshot, file)
                progress(R.string.cloud_uploading)
                val uploaded = client.upload(remote, file)
                notes.finishSync(snapshot.revision, key, uploaded.version, context.getString(R.string.cloud_uploaded))
            }
            SyncAction.DOWNLOAD -> {
                if (editing) return deferDownload(key)
                withTempZip { file ->
                    progress(R.string.cloud_downloading)
                    client.download(checkNotNull(remote), file)
                    progress(R.string.cloud_validating)
                    val staged = try {
                        notes.stageCloud(file)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        throw InvalidBackup()
                    }
                    if (editing) {
                        notes.discardImport(staged)
                        deferDownload(key)
                    } else {
                        mutable.update { it.copy(applying = true) }
                        val applied = notes.finishSync(snapshot.revision, key, remote.version,
                            context.getString(R.string.cloud_downloaded), staged)
                        if (!applied) {
                            notes.discardImport(staged)
                            throw DavError(412)
                        }
                    }
                }
            }
        }
    }

    private suspend fun deferDownload(key: String) {
        retryAfterEdit = true
        settings.syncStatus(key, context.getString(R.string.cloud_editing))
    }

    private suspend fun withTempZip(block: suspend (File) -> Unit) {
        val file = withContext(Dispatchers.IO) { File.createTempFile("dav-", ".zip", context.cacheDir) }
        try {
            block(file)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { file.delete() }
        }
    }
}
