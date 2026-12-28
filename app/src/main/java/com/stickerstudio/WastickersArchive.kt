package com.stickerstudio

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

data class ExtractedPack(
    val name: String,
    val trayFile: File?,
    val stickerFiles: List<File>,
    val warnings: List<String> = emptyList(),
    val author: String = "",
)

object WastickersArchive {
    private const val MAX_ENTRIES = 200
    private const val MAX_ENTRY_BYTES = 20L * 1024 * 1024
    private const val MAX_TOTAL_BYTES = 150L * 1024 * 1024
    private val IMAGE_EXTENSIONS = setOf("webp", "png", "jpg", "jpeg", "gif")
    private val TRAY_EXTENSIONS = setOf("png", "webp", "jpg", "jpeg")
    private val TRAY_STEMS = setOf("tray", "tray_icon", "icon")
    private val NATURAL_TOKEN = Regex("(\\d+|\\D+)")

    fun isArchiveName(name: String): Boolean {
        val lower = name.trim().lowercase(Locale.ROOT)
        return lower.endsWith(".wastickers") || lower.endsWith(".zip")
    }

    fun isZipStream(file: File): Boolean =
        runCatching {
            val header = ByteArray(4)
            file.inputStream().use { input ->
                input.read(header) == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
            }
        }
            .getOrDefault(false)

    fun isArchiveUri(context: Context, uri: Uri): Boolean {
        val displayName = resolveDisplayName(context, uri)
        if (isArchiveName(displayName)) return true
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull()?.lowercase(Locale.ROOT)
        if (mime == "application/zip" || mime == "application/x-zip-compressed") return true
        return runCatching {
            val header = ByteArray(4)
            context.contentResolver.openInputStream(uri)?.use { input ->
                input.read(header) == 4 &&
                    header[0] == 0x50.toByte() &&
                    header[1] == 0x4B.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
            } ?: false
        }
            .getOrDefault(false)
    }

    fun resolveDisplayName(context: Context, uri: Uri): String {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "Imported pack"
        runCatching {
            context.contentResolver
                .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) name = it.getString(0) ?: name }
        }
        return name
    }

    private fun stripArchiveExtension(name: String): String {
        val trimmed = name.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".wastickers") -> trimmed.dropLast(".wastickers".length)
            lower.endsWith(".zip") -> trimmed.dropLast(".zip".length)
            else -> trimmed
        }.trim()
    }

    private fun naturalCompare(a: String, b: String): Int {
        val ta = NATURAL_TOKEN.findAll(a.lowercase(Locale.ROOT)).map { it.value }.toList()
        val tb = NATURAL_TOKEN.findAll(b.lowercase(Locale.ROOT)).map { it.value }.toList()
        val count = minOf(ta.size, tb.size)
        for (i in 0 until count) {
            val xa = ta[i]
            val xb = tb[i]
            val na = xa.toLongOrNull()
            val nb = xb.toLongOrNull()
            val cmp = if (na != null && nb != null) na.compareTo(nb) else xa.compareTo(xb)
            if (cmp != 0) return cmp
        }
        return ta.size.compareTo(tb.size)
    }

    suspend fun extractWastickers(
        context: Context,
        uri: Uri,
        tempRoot: File,
    ): ExtractedPack {
        val archiveName = resolveDisplayName(context, uri)
        val coroutineCtx = currentCoroutineContext()
        val input =
            context.contentResolver.openInputStream(uri)
                ?: error("Could not open archive: $archiveName")
        return input.use { stream ->
            extractFromStream(stream, archiveName, tempRoot) {
                coroutineCtx.ensureActive()
            }
        }
    }

    fun extractFromStream(
        inputStream: InputStream,
        archiveName: String,
        tempRoot: File,
        checkpoint: () -> Unit = {},
    ): ExtractedPack {
        tempRoot.mkdirs()
        val canonicalRoot = tempRoot.canonicalFile
        val warnings = mutableListOf<String>()
        val extracted = mutableListOf<Pair<String, File>>()
        var titleFromTxt: String? = null
        var authorFromTxt: String? = null
        var contentsJsonRaw: String? = null
        var entryCount = 0
        var totalExtractedBytes = 0L

        ZipInputStream(inputStream).use { zip ->
            while (true) {
                checkpoint()
                val entry = zip.nextEntry ?: break
                var abortArchive = false
                var skipCloseEntry = false
                try {
                    if (entry.isDirectory) continue
                    val rawNormalized = entry.name.replace('\\', '/')
                    if (rawNormalized.contains('\u0000') || rawNormalized.split('/').any { it == ".." }) {
                        warnings += "Skipped unsafe path: ${entry.name}"
                        continue
                    }
                    val normalized = rawNormalized.trimStart('/')
                    if (normalized.isEmpty()) continue
                    if (normalized.startsWith("__MACOSX/") || normalized.contains("/__MACOSX/")) {
                        continue
                    }
                    val baseName = normalized.substringAfterLast('/')
                    if (baseName.isEmpty() || baseName.startsWith(".")) continue

                    entryCount++
                    if (entryCount > MAX_ENTRIES) {
                        warnings += "Archive exceeded $MAX_ENTRIES entries; remaining files skipped."
                        abortArchive = true
                        skipCloseEntry = true
                        break
                    }

                    val targetName = "${entryCount.toString().padStart(3, '0')}_${baseName.replace(Regex("[^a-zA-Z0-9._-]"), "_")}"
                    val outFile = File(canonicalRoot, targetName).canonicalFile
                    if (!outFile.path.startsWith(canonicalRoot.path + File.separator)) {
                        warnings += "Skipped unsafe path: ${entry.name}"
                        continue
                    }

                    var total = 0L
                    var tooBig = false
                    outFile.outputStream().use { out ->
                        val buffer = ByteArray(65536)
                        while (true) {
                            checkpoint()
                            val n = zip.read(buffer)
                            if (n < 0) break
                            total += n
                            totalExtractedBytes += n
                            if (total > MAX_ENTRY_BYTES || totalExtractedBytes > MAX_TOTAL_BYTES) {
                                tooBig = true
                                break
                            }
                            out.write(buffer, 0, n)
                        }
                    }
                    if (tooBig || total == 0L) {
                        outFile.delete()
                        if (totalExtractedBytes > MAX_TOTAL_BYTES) {
                            warnings += "Archive exceeded 150 MB uncompressed limit; remaining files skipped."
                            abortArchive = true
                            skipCloseEntry = true
                            break
                        }
                        if (tooBig) {
                            warnings += "Skipped $baseName (exceeds 20 MB); stopped reading archive for safety."
                            abortArchive = true
                            skipCloseEntry = true
                            break
                        }
                        continue
                    }

                    val lowerBase = baseName.lowercase(Locale.ROOT)
                    when (lowerBase) {
                        "title.txt" -> {
                            titleFromTxt =
                                outFile.readText(Charsets.UTF_8).trim().takeIf { it.isNotBlank() }
                            outFile.delete()
                        }
                        "contents.json" -> {
                            contentsJsonRaw = outFile.readText(Charsets.UTF_8)
                            outFile.delete()
                        }
                        "author.txt" -> {
                            authorFromTxt =
                                outFile.readText(Charsets.UTF_8).trim().takeIf { it.isNotBlank() }
                            outFile.delete()
                        }
                        else -> {
                            val ext = baseName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                            if (ext in IMAGE_EXTENSIONS) {
                                extracted += baseName to outFile
                            } else {
                                outFile.delete()
                            }
                        }
                    }
                } finally {
                    // Never drain an oversized/zip-bomb entry inside closeEntry().
                    if (!skipCloseEntry) {
                        zip.closeEntry()
                    }
                }
                if (abortArchive) break
            }
        }

        val jsonObj = contentsJsonRaw?.let { runCatching { JSONObject(it) }.getOrNull() }
        val jsonName = jsonObj?.optString("name")?.trim()?.takeIf { it.isNotBlank() }
        val jsonPublisher = jsonObj?.optString("publisher")?.trim()?.takeIf { it.isNotBlank() }
        val jsonTray = jsonObj?.optString("tray_image_file")?.trim()?.takeIf { it.isNotBlank() }
        val packName =
            (titleFromTxt
                    ?: jsonName
                    ?: stripArchiveExtension(archiveName).takeIf { it.isNotBlank() }
                    ?: "Imported pack")
                .take(128)
        val packAuthor = (authorFromTxt ?: jsonPublisher ?: "").take(128)

        val trayEntry =
            (jsonTray?.let { jt ->
                extracted.firstOrNull { it.first.equals(jt, ignoreCase = true) }
            })
                ?: extracted.firstOrNull { (name, _) ->
                    val stem = name.substringBeforeLast('.').lowercase(Locale.ROOT)
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    stem in TRAY_STEMS && ext in TRAY_EXTENSIONS
                }

        val stickerEntries =
            extracted
                .filter { it !== trayEntry }
                .sortedWith { a, b -> naturalCompare(a.first, b.first) }
                .map { it.second }

        return ExtractedPack(
            name = packName,
            trayFile = trayEntry?.second,
            stickerFiles = stickerEntries,
            warnings = warnings,
            author = packAuthor,
        )
    }

    private fun writePackToZip(repo: Repository, pack: PackContents, zip: ZipOutputStream) {
        fun putBytes(name: String, bytes: ByteArray) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(bytes)
            zip.closeEntry()
        }

        putBytes("title.txt", pack.pack.name.toByteArray(Charsets.UTF_8))
        putBytes(
            "author.txt",
            pack.pack.author.ifBlank { "Sticker Studio" }.toByteArray(Charsets.UTF_8),
        )

        if (pack.pack.tray.isNotBlank()) {
            val tray = File(repo.folder(pack.pack.id), pack.pack.tray)
            if (tray.isFile) {
                zip.putNextEntry(ZipEntry("tray.png"))
                tray.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }

        pack.stickers.forEachIndexed { index, sticker ->
            val file = repo.file(sticker)
            if (file.isFile) {
                val entryName = "${(index + 1).toString().padStart(2, '0')}.webp"
                zip.putNextEntry(ZipEntry(entryName))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    suspend fun exportWastickers(
        context: Context,
        repo: Repository,
        pack: PackContents,
        destUri: Uri,
    ) {
        val output =
            context.contentResolver.openOutputStream(destUri)
                ?: error("Could not open destination file")
        output.use { stream ->
            ZipOutputStream(stream).use { zip ->
                currentCoroutineContext().ensureActive()
                writePackToZip(repo, pack, zip)
            }
        }
    }

    suspend fun exportAllWastickers(
        context: Context,
        repo: Repository,
        packs: List<PackContents>,
        destUri: Uri,
        onProgress: (Float) -> Unit = {},
    ): Int {
        val nonEmpty = packs.filter { it.stickers.isNotEmpty() }
        require(nonEmpty.isNotEmpty()) { "No stickers to export yet." }
        val output =
            context.contentResolver.openOutputStream(destUri)
                ?: error("Could not open destination file")
        val usedNames = mutableSetOf<String>()
        output.use { stream ->
            ZipOutputStream(stream).use { outerZip ->
                nonEmpty.forEachIndexed { index, pack ->
                    currentCoroutineContext().ensureActive()
                    val base =
                        pack.pack.name
                            .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
                            .trim()
                            .ifBlank { "pack_${index + 1}" }
                    var fileName = "$base.wastickers"
                    var suffix = 2
                    while (!usedNames.add(fileName.lowercase(Locale.ROOT))) {
                        fileName = "${base}_${suffix++}.wastickers"
                    }
                    outerZip.putNextEntry(ZipEntry(fileName))
                    val nonClosingOut =
                        object : java.io.FilterOutputStream(outerZip) {
                            override fun write(b: ByteArray, off: Int, len: Int) {
                                out.write(b, off, len)
                            }

                            override fun close() {
                                out.flush()
                            }
                        }
                    ZipOutputStream(nonClosingOut).use { innerZip ->
                        writePackToZip(repo, pack, innerZip)
                    }
                    outerZip.closeEntry()
                    onProgress((index + 1).toFloat() / nonEmpty.size)
                }
            }
        }
        return nonEmpty.size
    }
}
