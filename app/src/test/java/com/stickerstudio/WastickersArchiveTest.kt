package com.stickerstudio

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WastickersArchiveTest {
    @Test
    fun detectsArchiveExtensions() {
        assertTrue(WastickersArchive.isArchiveName("cats.wastickers"))
        assertTrue(WastickersArchive.isArchiveName("MEMES.WASTICKERS"))
        assertTrue(WastickersArchive.isArchiveName("pack.zip"))
        assertFalse(WastickersArchive.isArchiveName("sticker.webp"))
        assertFalse(WastickersArchive.isArchiveName("clip.mp4"))
    }

    @Test
    fun extractsPackAndRejectsPathTraversal() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            fun add(name: String, content: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
            add("title.txt", "My Cat Pack\n".toByteArray(Charsets.UTF_8))
            add("author.txt", "Author".toByteArray(Charsets.UTF_8))
            add("tray.png", byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3))
            add("10.webp", "RIFF1234WEBP".toByteArray(Charsets.ISO_8859_1))
            add("2.webp", "RIFF5678WEBP".toByteArray(Charsets.ISO_8859_1))
            add("1.webp", "RIFF9999WEBP".toByteArray(Charsets.ISO_8859_1))
            add("../evil.webp", "RIFFEVILWEBP".toByteArray(Charsets.ISO_8859_1))
            add("__MACOSX/._1.webp", byteArrayOf(1, 2, 3))
        }

        val tempDir = Files.createTempDirectory("wastickers_test").toFile()
        try {
            val result =
                WastickersArchive.extractFromStream(
                    ByteArrayInputStream(baos.toByteArray()),
                    "fallback.wastickers",
                    tempDir,
                )
            assertEquals("My Cat Pack", result.name)
            assertNotNull(result.trayFile)
            assertEquals(3, result.stickerFiles.size)
            assertTrue(result.stickerFiles[0].name.endsWith("1.webp"))
            assertTrue(result.stickerFiles[1].name.endsWith("2.webp"))
            assertTrue(result.stickerFiles[2].name.endsWith("10.webp"))
            assertTrue(result.warnings.any { it.contains("unsafe path", ignoreCase = true) })
            assertTrue(tempDir.parentFile?.resolve("evil.webp")?.exists() != true)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun allowsLeadingSlashEntriesFromThirdPartyWastickers() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            fun add(name: String, content: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
            add("/title.txt", "Slash Pack\n".toByteArray(Charsets.UTF_8))
            add("/tray.png", byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3))
            add("/1763819900.webp", "RIFF1234WEBP".toByteArray(Charsets.ISO_8859_1))
            add("../evil.webp", "RIFFEVILWEBP".toByteArray(Charsets.ISO_8859_1))
        }

        val tempDir = Files.createTempDirectory("wastickers_slash_test").toFile()
        try {
            val result =
                WastickersArchive.extractFromStream(
                    ByteArrayInputStream(baos.toByteArray()),
                    "fallback.wastickers",
                    tempDir,
                )
            assertEquals("Slash Pack", result.name)
            assertNotNull(result.trayFile)
            assertEquals(1, result.stickerFiles.size)
            assertTrue(result.stickerFiles[0].name.endsWith("1763819900.webp"))
            assertTrue(result.warnings.any { it.contains("unsafe path", ignoreCase = true) })
            assertTrue(tempDir.parentFile?.resolve("evil.webp")?.exists() != true)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
