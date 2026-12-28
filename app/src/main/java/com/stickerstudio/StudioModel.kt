package com.stickerstudio

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ImportItem(val media: Incoming, val edit: Edit = Edit(), val reviewed: Boolean = false)

data class EditorTarget(
    val media: Incoming,
    val edit: Edit,
    val sticker: Sticker? = null,
    val pendingIndex: Int? = null,
) {
    var persist: (() -> Unit)? = null
    private var draftState by mutableStateOf(edit)
    var draft: Edit
        get() = draftState
        set(value) {
            draftState = value
            persist?.invoke()
        }

    val undo = mutableStateListOf<Edit>()
    val redo = mutableStateListOf<Edit>()
}

class StudioModel(app: Application) : AndroidViewModel(app) {
    val repo = Repository(app)
    val packs =
        repo.dao
            .observe()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    var selected by mutableStateOf<String?>(null)
    private val sessions = app.getSharedPreferences("import_sessions", 0)
    private var darkAmoledState by mutableStateOf(sessions.getBoolean("dark_amoled", true))
    var isDarkAmoled: Boolean
        get() = darkAmoledState
        set(value) {
            darkAmoledState = value
            sessions.edit().putBoolean("dark_amoled", value).apply()
        }
    private var destinationState by mutableStateOf(sessions.getString("destination", null))
    var destination: String?
        get() = destinationState
        set(value) { destinationState = value; sessions.edit().putString("destination", value).apply() }
    private var pendingState by
        mutableStateOf<List<ImportItem>>(SessionStore.restore(app, sessions))
    var pending: List<ImportItem>
        get() = pendingState
        set(value) {
            pendingState = value
            SessionStore.save(sessions, value)
        }

    var errors by mutableStateOf<List<String>>(emptyList())
    var message by mutableStateOf<String?>(null)
    var busy by mutableStateOf<String?>(null)
    private val _progress = MutableStateFlow(0f)
    val progress: StateFlow<Float> = _progress.asStateFlow()
    private val editorStoreLock = Any()
    private var editorSaveGen = 0L
    private var pendingEditorJson: String? = null
    private var editorSaveJob: Job? = null
    private var editorState by mutableStateOf<EditorTarget?>(null)
    var editor: EditorTarget?
        get() = editorState
        set(value) {
            editorState?.persist = null
            editorState = value
            editorSaveJob?.cancel()
            val raw = SessionStore.encodeEditor(value)
            synchronized(editorStoreLock) {
                ++editorSaveGen
                pendingEditorJson = null
                SessionStore.saveEditorRaw(sessions, raw)
            }
            value?.persist = {
                val snapshot = SessionStore.encodeEditor(value)
                val nextGen = synchronized(editorStoreLock) {
                    pendingEditorJson = snapshot
                    ++editorSaveGen
                }
                editorSaveJob?.cancel()
                editorSaveJob =
                    viewModelScope.launch(Dispatchers.IO) {
                        delay(250)
                        synchronized(editorStoreLock) {
                            if (nextGen == editorSaveGen) {
                                SessionStore.saveEditorRaw(sessions, snapshot)
                                pendingEditorJson = null
                            }
                        }
                    }
            }
        }

    override fun onCleared() {
        synchronized(editorStoreLock) {
            val pendingJson = pendingEditorJson
            if (pendingJson != null) {
                SessionStore.saveEditorRaw(sessions, pendingJson)
                pendingEditorJson = null
            }
        }
        super.onCleared()
    }

    private var work: Job? = null

    private suspend fun <T> mutate(block: suspend () -> T): T =
        withContext(Dispatchers.IO) { mutationGate.withLock { block() } }

    companion object {
        private val mutationGate = Mutex()
    }

    init {
        val initialPending = pendingState.toList()
        viewModelScope.launch {
            val restored = mutate {
                repo.ensureSystemFolders()
                val contents = repo.dao.all()
                contents.forEach { repo.cleanup(it.pack.id) }
                val originals = contents.flatMap { it.stickers }.map { it.original }
                val alreadySaved =
                    initialPending.filter { item ->
                        originals.any { it.endsWith("_" + item.media.file.name) }
                    }
                val filteredPending = initialPending.filterNot { it in alreadySaved }
                if (alreadySaved.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        pending = filteredPending
                    }
                    alreadySaved.forEach { it.media.file.delete() }
                }
                SessionStore.restoreEditor(repo, sessions, filteredPending)
            }
            if (editor == null && restored != null) editor = restored
        }
        // Only abandoned, uncommitted imports live in this legacy cache folder.
        val activeFiles = initialPending.map { it.media.file }.toSet()
        viewModelScope.launch(Dispatchers.IO) {
            File(app.cacheDir, "imports")
                .listFiles()
                ?.filter { candidate ->
                    candidate !in activeFiles &&
                        System.currentTimeMillis() - candidate.lastModified() > 24 * 60 * 60 * 1000L
                }
                ?.forEach { it.delete() }
        }
    }

    fun action(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                mutate { block() }
            } catch (c: CancellationException) {
                throw c
            } catch (e: Exception) {
                message = e.message ?: "Operation failed"
            }
        }
    }

    fun create(name: String, author: String = "", onCreated: (Pack) -> Unit = {}) {
        action {
            val p = repo.create(name, author = author)
            withContext(Dispatchers.Main) { onCreated(p) }
        }
    }

    fun removePack(id: String) {
        if (destination == id) destination = null
        if (selected == id) selected = null
        action { repo.removePack(id) }
    }

    fun receive(uris: List<Uri>) {
        if (busy != null) {
            message = "Finish or cancel the current operation before importing more files."
            return
        }
        busy = "Checking shared files"
        _progress.value = 0f
        work =
            viewModelScope.launch {
                val collected = mutableListOf<ImportItem>()
                val archiveUris = mutableListOf<Uri>()
                val failures = mutableListOf<String>()
                try {
                    val app = getApplication<Application>()
                    for ((i, uri) in uris.withIndex()) {
                        ensureActive()
                        try {
                            val isArchive = withContext(Dispatchers.IO) {
                                WastickersArchive.isArchiveUri(app, uri)
                            }
                            if (isArchive) {
                                archiveUris += uri
                            } else {
                                val copied =
                                    withContext(Dispatchers.IO) {
                                        MediaEngine.copyIncoming(app, uri)
                                    }
                                collected += ImportItem(copied)
                            }
                        } catch (c: CancellationException) {
                            throw c
                        } catch (e: Exception) {
                            failures += "File ${i+1}: ${e.message}"
                        }
                        _progress.value = (i + 1).toFloat() / uris.size
                    }
                } finally {
                    pending = pending + collected
                    errors = errors + failures
                    busy = null
                }
                if (archiveUris.isNotEmpty()) {
                    importWastickers(archiveUris)
                }
            }
    }

    fun importWastickers(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (busy != null) {
            message = "Finish or cancel the current operation before importing more files."
            return
        }
        busy = "Importing sticker pack"
        _progress.value = 0f
        work =
            viewModelScope.launch {
                val app = getApplication<Application>()
                val failures = mutableListOf<String>()
                var totalImported = 0
                var packsCreated = 0
                var firstPackId: String? = null
                var lastPackName = ""
                try {
                    for ((archiveIdx, uri) in uris.withIndex()) {
                        ensureActive()
                        val tempRoot = File(app.cacheDir, "wastickers_${UUID.randomUUID()}")
                        try {
                            val extracted =
                                withContext(Dispatchers.IO) {
                                    WastickersArchive.extractWastickers(app, uri, tempRoot)
                                }
                            failures += extracted.warnings
                            if (extracted.stickerFiles.isEmpty()) {
                                failures += "${extracted.name}: No sticker images found in archive."
                                continue
                            }
                            val chunks = extracted.stickerFiles.chunked(30)
                            val totalStickers = extracted.stickerFiles.size
                            var processedInArchive = 0
                            for ((chunkIdx, chunk) in chunks.withIndex()) {
                                ensureActive()
                                val packName =
                                    if (chunks.size == 1) extracted.name
                                    else "${extracted.name.take(120)} (${chunkIdx + 1})"
                                var createdPackId: String? = null
                                try {
                                    mutate {
                                        val pack = repo.create(packName, author = extracted.author)
                                        createdPackId = pack.id
                                        packsCreated++
                                        if (firstPackId == null) {
                                            firstPackId = pack.id
                                            lastPackName = pack.name
                                        }
                                        val dir = repo.folder(pack.id)
                                        var trayName = ""
                                        var insertedCount = 0
                                        if (chunkIdx == 0 && extracted.trayFile != null) {
                                            runCatching {
                                                val bmp = MediaEngine.firstFrame(extracted.trayFile)
                                                try {
                                                    val tn = "tray_${UUID.randomUUID()}.png"
                                                    MediaEngine.writeTray(bmp, File(dir, tn))
                                                    trayName = tn
                                                } finally {
                                                    bmp.recycle()
                                                }
                                            }
                                        }
                                        for (stickerFile in chunk) {
                                            ensureActive()
                                            val sid = UUID.randomUUID().toString()
                                            val out = File(dir, "$sid.webp")
                                            val original =
                                                File(dir, "${sid}_original_${stickerFile.name}")
                                            var committed = false
                                            try {
                                                val media =
                                                    MediaEngine.inspect(stickerFile, stickerFile.name)
                                                val duration =
                                                    MediaEngine.convert(media, Edit(), out) {}
                                                stickerFile.copyTo(original, overwrite = true)
                                                if (trayName.isEmpty()) {
                                                    val b = MediaEngine.firstFrame(out)
                                                    try {
                                                        val tn = "tray_${UUID.randomUUID()}.png"
                                                        MediaEngine.writeTray(b, File(dir, tn))
                                                        trayName = tn
                                                    } finally {
                                                        b.recycle()
                                                    }
                                                }
                                                repo.db.runInTransaction {
                                                    val current =
                                                        repo.dao.pack(pack.id)
                                                            ?: error("Pack was deleted")
                                                    repo.dao.insert(
                                                        Sticker(
                                                            sid,
                                                            pack.id,
                                                            out.name,
                                                            original.name,
                                                            media.kind,
                                                            Edit().json(),
                                                            insertedCount,
                                                            duration,
                                                        )
                                                    )
                                                    repo.dao.update(
                                                        current.pack.copy(
                                                            version = current.pack.version + 1,
                                                            tray = trayName,
                                                        )
                                                    )
                                                }
                                                committed = true
                                                insertedCount++
                                                totalImported++
                                            } catch (c: CancellationException) {
                                                throw c
                                            } catch (e: Exception) {
                                                failures += "${stickerFile.name}: ${e.message}"
                                            } finally {
                                                if (!committed) {
                                                    out.delete()
                                                    original.delete()
                                                }
                                                processedInArchive++
                                                _progress.value =
                                                    (archiveIdx +
                                                        processedInArchive.toFloat() / totalStickers) /
                                                        uris.size
                                            }
                                        }
                                        repo.cleanup(pack.id)
                                        repo.notifyChange()
                                    }
                                } finally {
                                    val cid = createdPackId
                                    if (cid != null) {
                                        withContext(NonCancellable + Dispatchers.IO) {
                                            mutationGate.withLock {
                                                val check = repo.dao.pack(cid)
                                                if (check != null && check.stickers.isEmpty()) {
                                                    repo.removePack(cid)
                                                    packsCreated--
                                                    if (firstPackId == cid) firstPackId = null
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } catch (c: CancellationException) {
                            throw c
                        } catch (e: Exception) {
                            failures += "Archive ${archiveIdx + 1}: ${e.message}"
                        } finally {
                            tempRoot.deleteRecursively()
                        }
                    }
                    message =
                        if (totalImported == 0) {
                            "No stickers could be imported from the selected archive."
                        } else if (packsCreated == 1) {
                            "Imported $totalImported sticker${if (totalImported == 1) "" else "s"} into \"$lastPackName\""
                        } else {
                            "Imported $totalImported stickers into $packsCreated packs."
                        }
                } catch (c: CancellationException) {
                    message = "Import cancelled. $totalImported completed stickers kept."
                } finally {
                    errors = errors + failures
                    if (pending.isEmpty()) firstPackId?.let { selected = it }
                    busy = null
                }
            }
    }

    fun exportWastickers(pack: PackContents, destUri: Uri) {
        if (busy != null) {
            message = "Finish or cancel the current operation before exporting."
            return
        }
        busy = "Exporting .wastickers"
        _progress.value = 0.25f
        work =
            viewModelScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        WastickersArchive.exportWastickers(
                            getApplication(),
                            repo,
                            pack,
                            destUri,
                        )
                    }
                    _progress.value = 1f
                    message = "Exported ${pack.pack.name}.wastickers"
                } catch (c: CancellationException) {
                    message = "Export cancelled."
                } catch (e: Exception) {
                    message = e.message ?: "Could not export pack"
                } finally {
                    busy = null
                }
            }
    }

    fun exportAllWastickers(packs: List<PackContents>, destUri: Uri) {
        if (busy != null) {
            message = "Finish or cancel the current operation before exporting."
            return
        }
        busy = "Exporting all packs"
        _progress.value = 0f
        work =
            viewModelScope.launch {
                try {
                    val count =
                        withContext(Dispatchers.IO) {
                            WastickersArchive.exportAllWastickers(
                                getApplication(),
                                repo,
                                packs,
                                destUri,
                            ) { _progress.value = it }
                        }
                    _progress.value = 1f
                    message =
                        "Exported $count pack${if (count == 1) "" else "s"} to backup .zip! You can save or share it straight to Google Drive."
                } catch (c: CancellationException) {
                    message = "Export cancelled."
                } catch (e: Exception) {
                    message = e.message ?: "Could not export packs"
                } finally {
                    busy = null
                }
            }
    }

    fun discard() {
        if (busy != null) {
            message = "Finish or cancel the current operation first."
            return
        }
        val discarded = pending
        pending = emptyList()
        viewModelScope.launch(Dispatchers.IO) {
            discarded.forEach { it.media.file.delete() }
        }
    }

    fun drop(index: Int) {
        if (busy != null) {
            message = "Finish or cancel the current operation first."
            return
        }
        val discarded = pending.getOrNull(index) ?: return
        pending = pending.filterIndexed { i, _ -> i != index }
        viewModelScope.launch(Dispatchers.IO) {
            discarded.media.file.delete()
        }
    }

    fun openEditor(s: Sticker) {
        action {
            val media = MediaEngine.inspect(repo.original(s))
            withContext(Dispatchers.Main) { editor = EditorTarget(media, Edit.parse(s.edit), s) }
        }
    }

    fun editIncoming(index: Int) {
        val item = pending.getOrNull(index) ?: return
        editor = EditorTarget(item.media, item.edit, pendingIndex = index)
    }

    fun acceptEdit(edit: Edit) {
        if (busy != null) return
        val target = editor ?: return
        if (target.pendingIndex != null) {
            pending =
                pending.mapIndexed { i, item ->
                    if (i == target.pendingIndex) item.copy(edit = edit, reviewed = true) else item
                }
            editor = null
            return
        }
        val sticker = target.sticker ?: return
        busy = "Saving sticker"
        _progress.value = 0f
        work =
            viewModelScope.launch {
                val dir = repo.folder(sticker.packId)
                val asset = "${sticker.id}_${UUID.randomUUID()}.webp"
                val out = File(dir, asset)
                var committed = false
                try {
                    mutate {
                        val duration =
                            MediaEngine.convert(target.media, edit, out) { _progress.value = it }
                        ensureActive()
                        repo.db.runInTransaction {
                            val current =
                                repo.dao.sticker(sticker.id) ?: error("Sticker was removed")
                            repo.dao.update(
                                current.copy(asset = asset, edit = edit.json(), duration = duration)
                            )
                            val p = repo.dao.pack(sticker.packId)?.pack ?: error("Pack was deleted")
                            repo.dao.update(p.copy(version = p.version + 1))
                            repo.normalizePublished(sticker.packId)
                        }
                        committed = true
                        repo.cleanup(sticker.packId)
                        repo.notifyChange()
                    }
                    editor = null
                    message = "Sticker saved"
                } catch (c: CancellationException) {
                    message = "Edit cancelled. Saved sticker kept."
                } catch (e: Exception) {
                    message = e.message ?: "Could not save sticker"
                } finally {
                    if (!committed) out.delete()
                    busy = null
                }
            }
    }

    fun saveImports(packId: String) {
        if (busy != null) {
            message = "Finish or cancel the current operation first."
            return
        }
        val batch = pending.toList()
        if (batch.isEmpty()) return
        busy = "Creating stickers"
        _progress.value = 0f
        work =
            viewModelScope.launch {
                val completed = mutableSetOf<File>()
                val failures = mutableListOf<String>()
                try {
                    for ((i, item) in batch.withIndex()) {
                        ensureActive()
                        val id = UUID.randomUUID().toString()
                        val dir = repo.folder(packId)
                        val out = File(dir, "$id.webp")
                        val original = File(dir, "${id}_original_${item.media.file.name}")
                        var committed = false
                        try {
                            mutate {
                                val c =
                                    repo.dao.pack(packId) ?: error("Destination pack was deleted")
                                if (!c.pack.isSystem) {
                                    require(c.stickers.size < 30) { "Pack is full (30 stickers)" }
                                }
                                require(
                                    !item.media.animated ||
                                        item.media.duration <= 10000 ||
                                        item.reviewed
                                ) {
                                    "Open Edit and trim this clip to 10 seconds or less"
                                }
                                val duration =
                                    MediaEngine.convert(item.media, item.edit, out) {
                                        _progress.value = (i + it) / batch.size
                                    }
                                ensureActive()
                                item.media.file.inputStream().use { input ->
                                    original.outputStream().use { output ->
                                        val buffer = ByteArray(65536)
                                        while (true) {
                                            ensureActive()
                                            val n = input.read(buffer)
                                            if (n < 0) break
                                            output.write(buffer, 0, n)
                                        }
                                    }
                                }
                                ensureActive()
                                val tray =
                                    if (c.pack.tray.isEmpty()) "tray_${UUID.randomUUID()}.png"
                                    else c.pack.tray
                                if (c.pack.tray.isEmpty()) {
                                    val b = MediaEngine.firstFrame(out)
                                    try {
                                        MediaEngine.writeTray(b, File(dir, tray))
                                    } finally {
                                        b.recycle()
                                    }
                                }
                                ensureActive()
                                repo.db.runInTransaction {
                                    val current =
                                        repo.dao.pack(packId)
                                            ?: error("Destination pack was deleted")
                                    if (!current.pack.isSystem) {
                                        require(current.stickers.size < 30) { "Pack is full" }
                                    }
                                    repo.dao.insert(
                                        Sticker(
                                            id,
                                            packId,
                                            out.name,
                                            original.name,
                                            item.media.kind,
                                            item.edit.json(),
                                            (current.stickers.maxOfOrNull { it.position } ?: -1) +
                                                1,
                                            duration,
                                        )
                                    )
                                    repo.dao.update(
                                        current.pack.copy(
                                            version = current.pack.version + 1,
                                            tray = tray,
                                        )
                                    )
                                    repo.normalizePublished(packId)
                                }
                                committed = true
                                repo.cleanup(packId)
                                completed += item.media.file
                                repo.notifyChange()
                            }
                        } catch (c: CancellationException) {
                            throw c
                        } catch (e: Exception) {
                            failures += "${item.media.name}: ${e.message}"
                        } finally {
                            if (!committed) {
                                out.delete()
                                original.delete()
                                withContext(NonCancellable + Dispatchers.IO) {
                                    mutationGate.withLock { repo.cleanup(packId) }
                                }
                            }
                        }
                    }
                    message = "Saved ${completed.size} sticker${if(completed.size==1)"" else "s"}"
                } catch (c: CancellationException) {
                    message = "Import cancelled. ${completed.size} completed stickers kept."
                } finally {
                    pending = pending.filterNot { it.media.file in completed }
                    val toDelete = completed.toList()
                    if (toDelete.isNotEmpty()) {
                        viewModelScope.launch(Dispatchers.IO) {
                            toDelete.forEach { it.delete() }
                        }
                    }
                    errors = errors + failures
                    selected = packId
                    busy = null
                }
            }
    }

    fun cancel() {
        work?.cancel()
    }
}
