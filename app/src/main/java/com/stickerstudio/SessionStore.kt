package com.stickerstudio

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

object SessionStore {
    private fun allowedImportRoots(context: Context): List<File> =
        listOf(File(context.filesDir, "imports"), File(context.cacheDir, "imports")).map {
            it.canonicalFile
        }

    private fun allowedEditorRoots(context: Context): List<File> =
        allowedImportRoots(context) + File(context.filesDir, "collection").canonicalFile

    private fun isInsideAny(file: File, roots: List<File>): Boolean =
        roots.any { root ->
            val p = file.path
            val rp = root.path
            p == rp || p.startsWith(rp + File.separator)
        }

    fun encodeEditor(target: EditorTarget?): String? =
        target?.let { t ->
            val m = t.media
            JSONObject()
                .put("path", m.file.path)
                .put("name", m.name)
                .put("kind", m.kind)
                .put("duration", m.duration)
                .put("width", m.width)
                .put("height", m.height)
                .put("edit", t.edit.json())
                .put("draft", t.draft.json())
                .put("sticker", t.sticker?.id)
                .put("index", t.pendingIndex)
                .toString()
        }

    fun saveEditorRaw(store: SharedPreferences, raw: String?) {
        store.edit().putString("editor", raw).apply()
    }

    fun saveEditor(store: SharedPreferences, target: EditorTarget?) {
        saveEditorRaw(store, encodeEditor(target))
    }

    fun restoreEditor(
        repo: Repository,
        store: SharedPreferences,
        pendingItems: List<ImportItem> = emptyList(),
    ): EditorTarget? {
        val raw = store.getString("editor", null) ?: return null
        val restored =
            runCatching {
                    val o = JSONObject(raw)
                    val file = File(o.getString("path")).canonicalFile
                    if (!file.isFile || !isInsideAny(file, allowedEditorRoots(repo.context))) {
                        return@runCatching null
                    }
                    val sticker =
                        if (!o.isNull("sticker")) {
                            repo.dao.sticker(o.getString("sticker")) ?: return@runCatching null
                        } else null
                    val savedIndex = if (!o.isNull("index")) o.getInt("index") else null
                    val resolvedIndex =
                        if (savedIndex != null && sticker == null) {
                            val matched =
                                pendingItems.indexOfFirst {
                                    it.media.file.canonicalFile == file
                                }
                            if (matched < 0) return@runCatching null else matched
                        } else {
                            null
                        }
                    EditorTarget(
                            Incoming(
                                file,
                                o.getString("name"),
                                o.getString("kind"),
                                o.getInt("duration"),
                                o.getInt("width"),
                                o.getInt("height"),
                            ),
                            Edit.parse(o.getString("edit")),
                            sticker,
                            resolvedIndex,
                        )
                        .also { it.draft = Edit.parse(o.getString("draft")) }
                }
                .getOrNull()
        if (restored == null) {
            store.edit().remove("editor").apply()
        }
        return restored
    }

    fun save(store: SharedPreferences, items: List<ImportItem>) {
        val data = JSONArray()
        items.forEach { item ->
            val m = item.media
            data.put(
                JSONObject()
                    .put("path", m.file.path)
                    .put("name", m.name)
                    .put("kind", m.kind)
                    .put("duration", m.duration)
                    .put("width", m.width)
                    .put("height", m.height)
                    .put("edit", item.edit.json())
                    .put("reviewed", item.reviewed)
            )
        }
        store.edit().putString("pending", data.toString()).apply()
    }

    fun restore(context: Context, store: SharedPreferences): List<ImportItem> =
        runCatching {
                val data = JSONArray(store.getString("pending", "[]"))
                val roots = allowedImportRoots(context)
                (0 until data.length()).mapNotNull { i ->
                    val o = data.getJSONObject(i)
                    val file = File(o.getString("path")).canonicalFile
                    if (!file.isFile || file.parentFile?.let { it in roots } != true) null
                    else
                        ImportItem(
                            Incoming(
                                file,
                                o.getString("name"),
                                o.getString("kind"),
                                o.getInt("duration"),
                                o.getInt("width"),
                                o.getInt("height"),
                            ),
                            Edit.parse(o.getString("edit")),
                            o.optBoolean("reviewed"),
                        )
                }
            }
            .getOrDefault(emptyList())
}
