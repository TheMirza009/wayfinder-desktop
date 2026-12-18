// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder

import com.droid.wayfinder.data.fs.FileOperations
import com.droid.wayfinder.data.fs.FileRepository
import com.droid.wayfinder.data.fs.FsPath
import com.droid.wayfinder.data.fs.LocalFileSystem
import com.droid.wayfinder.data.archive.ZipFileSystem
import kotlinx.coroutines.runBlocking
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream

class TarAndPhoneTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun testFsPathArchiveSplitting() {
        val gzSplit = FsPath.zipSplit("/home/user/archive.tar.gz!/nested/document.txt")
        assertNotNull(gzSplit)
        assertEquals("/home/user/archive.tar.gz", gzSplit!!.first)
        assertEquals("nested/document.txt", gzSplit.second)

        val tgzSplit = FsPath.zipSplit("/data/backup.tgz!")
        assertNotNull(tgzSplit)
        assertEquals("/data/backup.tgz", tgzSplit!!.first)
        assertEquals("", tgzSplit.second)

        val tarSplit = FsPath.zipSplit("/storage/emulated/10/files.tar!/hello.txt")
        assertNotNull(tarSplit)
        assertEquals("/storage/emulated/10/files.tar", tarSplit!!.first)
        assertEquals("hello.txt", tarSplit.second)

        val zipSplit = FsPath.zipSplit("/data/archive.zip!/a/b")
        assertNotNull(zipSplit)
        assertEquals("/data/archive.zip", zipSplit!!.first)
        assertEquals("a/b", zipSplit.second)

        // Non-archive path
        assertEquals(null, FsPath.zipSplit("/home/user/archive.tar.gz"))
    }

    @Test
    fun testFsPathNameAndCrumbs() {
        assertEquals("archive.tar.gz", FsPath.name("/home/user/archive.tar.gz!"))
        assertEquals("document.txt", FsPath.name("/home/user/archive.tar.gz!/nested/document.txt"))
    }

    @Test
    fun testTarSecurityRejectsTraversalAndSymlinks() = runBlocking {
        val tarGzFile = tmp.newFile("malicious.tar.gz")
        FileOutputStream(tarGzFile).use { fos ->
            GzipCompressorOutputStream(fos).use { gzos ->
                TarArchiveOutputStream(gzos).use { tos ->
                    // 1. Symlink entry pointing outside
                    val symEntry = TarArchiveEntry("evil_link", org.apache.commons.compress.archivers.tar.TarConstants.LF_SYMLINK)
                    symEntry.linkName = "/etc/passwd"
                    tos.putArchiveEntry(symEntry)
                    tos.closeArchiveEntry()

                    // 2. Normal file entry
                    val data = "Safe content".toByteArray()
                    val normal = TarArchiveEntry("safe/ok.txt")
                    normal.size = data.size.toLong()
                    tos.putArchiveEntry(normal)
                    tos.write(data)
                    tos.closeArchiveEntry()
                }
            }
        }

        // Browsing ignores the symlink entry
        val zfs = ZipFileSystem()
        val rootPath = FsPath.zipRoot(tarGzFile.path)
        val rootEntries = zfs.list(rootPath)
        assertEquals(listOf("safe"), rootEntries.map { it.name })

        // Extracting ignores the symlink entry and extracts only safe/ok.txt
        val outParent = tmp.newFolder("tar_sec_out")
        val localFs = LocalFileSystem()
        val repo = FileRepository(localFs, localFs, null)
        val ops = FileOperations(repo)
        val extractedDir = ops.extract(tarGzFile.path, outParent.path, onProgress = {})
        org.junit.Assert.assertFalse(File(extractedDir, "evil_link").exists())
        assertTrue(File(extractedDir, "safe/ok.txt").exists())

        // Tar with ../ traversal aborts extraction with IOException
        val slipTar = tmp.newFile("slip.tar.gz")
        FileOutputStream(slipTar).use { fos ->
            GzipCompressorOutputStream(fos).use { gzos ->
                TarArchiveOutputStream(gzos).use { tos ->
                    val data = "pwn".toByteArray()
                    val escape = TarArchiveEntry("../../escape.txt")
                    escape.size = data.size.toLong()
                    tos.putArchiveEntry(escape)
                    tos.write(data)
                    tos.closeArchiveEntry()
                }
            }
        }
        try {
            ops.extract(slipTar.path, outParent.path, onProgress = {})
            org.junit.Assert.fail("Expected IOException for tar-slip")
        } catch (_: java.io.IOException) {}
    }

    @Test
    fun testTarGzBrowsingAndReading() {
        val tarGzFile = tmp.newFile("sample.tar.gz")
        FileOutputStream(tarGzFile).use { fos ->
            GzipCompressorOutputStream(fos).use { gzos ->
                TarArchiveOutputStream(gzos).use { tos ->
                    // Add directory entry
                    val dirEntry = TarArchiveEntry("docs/")
                    tos.putArchiveEntry(dirEntry)
                    tos.closeArchiveEntry()

                    // Add file 1 inside directory
                    val content1 = "Hello, TarGz world!".toByteArray()
                    val fileEntry1 = TarArchiveEntry("docs/readme.txt")
                    fileEntry1.size = content1.size.toLong()
                    tos.putArchiveEntry(fileEntry1)
                    tos.write(content1)
                    tos.closeArchiveEntry()

                    // Add file 2 at root
                    val content2 = "Root file content".toByteArray()
                    val fileEntry2 = TarArchiveEntry("info.log")
                    fileEntry2.size = content2.size.toLong()
                    tos.putArchiveEntry(fileEntry2)
                    tos.write(content2)
                    tos.closeArchiveEntry()
                }
            }
        }

        val zfs = ZipFileSystem()
        val rootPath = FsPath.zipRoot(tarGzFile.path)

        // List root
        val rootEntries = zfs.list(rootPath)
        val names = rootEntries.map { it.name }
        assertTrue(names.contains("docs"))
        assertTrue(names.contains("info.log"))

        // List docs/
        val docsPath = FsPath.child(rootPath, "docs")
        val docsEntries = zfs.list(docsPath)
        assertEquals(1, docsEntries.size)
        assertEquals("readme.txt", docsEntries[0].name)

        // Read docs/readme.txt
        val readmePath = FsPath.child(rootPath, "docs/readme.txt")
        val content = zfs.openInput(readmePath).bufferedReader().readText()
        assertEquals("Hello, TarGz world!", content)

        // Summary
        val summary = ZipFileSystem.summary(tarGzFile)
        assertEquals(3, summary.total)
    }

    @Test
    fun testTarGzExtraction() = runBlocking {
        val tarGzFile = tmp.newFile("package.tar.gz")
        val fileData = "Extract me please!".toByteArray()
        FileOutputStream(tarGzFile).use { fos ->
            GzipCompressorOutputStream(fos).use { gzos ->
                TarArchiveOutputStream(gzos).use { tos ->
                    val fileEntry = TarArchiveEntry("subfolder/data.txt")
                    fileEntry.size = fileData.size.toLong()
                    tos.putArchiveEntry(fileEntry)
                    tos.write(fileData)
                    tos.closeArchiveEntry()
                }
            }
        }

        val outParent = tmp.newFolder("output")
        val localFs = LocalFileSystem()
        val repo = FileRepository(localFs, localFs, null)
        val ops = FileOperations(repo)

        val extractedDir = ops.extract(tarGzFile.path, outParent.path, onProgress = {})
        val extractedFile = File(extractedDir, "subfolder/data.txt")
        assertTrue(extractedFile.exists())
        assertEquals("Extract me please!", extractedFile.readText())
    }
}
