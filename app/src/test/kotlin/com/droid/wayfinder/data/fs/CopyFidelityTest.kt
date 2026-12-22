// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.fs

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A copy, or a move to another drive, keeps links, dates and permissions (BT-049, BT-050, BT-051). */
class CopyFidelityTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var source: File
    private lateinit var out: File
    private val local = LocalFileSystem()

    /** Refuses the quick rename, as when the destination is on another drive. */
    private val otherDrive = object : FileSystem by local {
        override fun move(src: String, dstPath: String) = false
    }

    @Before fun setUp() {
        source = tmp.newFolder("source")
        out = tmp.newFolder("out")
    }

    private fun transfer(path: File, move: Boolean, conflict: Conflict = Conflict.KeepBoth) = runBlocking {
        FileOperations(FileRepository(otherDrive, otherDrive, null)).transfer(listOf(path.path), out.path, move, conflict) {}
    }

    private fun link(name: String, target: String): Path = Files.createSymbolicLink(File(source, name).toPath(), Path.of(target))
    private fun linkTarget(path: String) = Files.readSymbolicLink(File(out, path).toPath()).toString()
    private fun permissions(file: File) = PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath()))
    private fun setPermissions(file: File, value: String) = Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString(value))

    private fun addLinks() {
        File(source, "real").mkdirs()
        File(source, "real/a.txt").writeText("a")
        link("toFolder", "real")
        link("toFile", "real/a.txt")
        link("broken", "missing")
    }

    private fun assertLinksKept() {
        assertEquals("real", linkTarget("source/toFolder"))
        assertEquals("real/a.txt", linkTarget("source/toFile"))
        assertEquals("missing", linkTarget("source/broken"))
        assertEquals("a", File(out, "source/real/a.txt").readText())
    }

    @Test fun copyKeepsLinks() {
        addLinks()
        transfer(source, move = false)
        assertLinksKept()
    }

    @Test fun moveToAnotherDriveKeepsLinks() {
        addLinks()
        transfer(source, move = true)
        assertLinksKept()
        assertFalse(source.exists())
    }

    @Test fun aLinkSelectedDirectlyStaysALink() {
        val target = File(source, "real").apply { mkdirs() }
        File(target, "a.txt").writeText("a")
        transfer(link("toFolder", target.path).toFile(), move = true)
        assertEquals(target.path, linkTarget("toFolder"))
        assertTrue("the target is untouched", File(target, "a.txt").isFile)
    }

    @Test fun replacingAFileWithALinkLeavesTheLinksTargetAlone() {
        val target = File(source, "a.txt").apply { writeText("target") }
        File(out, "link").writeText("old")
        transfer(link("link", target.path).toFile(), move = false, conflict = Conflict.Replace)
        assertEquals(target.path, linkTarget("link"))
        assertEquals("target", target.readText())
        assertEquals("nothing left behind", listOf("link"), out.list()!!.toList())
    }

    @Test fun copyKeepsDatesAndPermissions() {
        val script = File(source, "run.sh").apply { writeText("#!/bin/sh") }
        val secret = File(source, "sub/secret").apply { parentFile.mkdirs(); writeText("s") }
        setPermissions(script, "rwxr-xr-x")
        setPermissions(secret, "r--------")
        setPermissions(secret.parentFile, "r-x------")
        val dates = mapOf(script to 1_500_000_000_000L, secret to 1_400_000_000_000L, source to 1_200_000_000_000L)
        dates.forEach { (file, date) -> assertTrue(file.setLastModified(date)) }
        try {
            transfer(source, move = false)
            assertEquals("rwxr-xr-x", permissions(File(out, "source/run.sh")))
            assertEquals("r--------", permissions(File(out, "source/sub/secret")))
            assertEquals("r-x------", permissions(File(out, "source/sub")))
            dates.forEach { (file, date) ->
                assertEquals(file.name, date, File(out, "source/${file.relativeTo(source).path}").lastModified())
            }
        } finally {
            // Lets TemporaryFolder delete them.
            listOf(File(source, "sub"), File(out, "source/sub")).forEach { if (it.exists()) setPermissions(it, "rwx------") }
        }
    }

    @Test fun moveThatWouldLoseALinkStopsAndKeepsTheSource() {
        addLinks()
        // Stands in for a server: it can't hold links.
        val server = object : FileSystem by local {
            private fun real(path: String) = out.path + "/" + path.substringAfter("://host").trimStart('/')
            override fun stat(path: String) = local.stat(real(path))
            override fun exists(path: String) = local.exists(real(path))
            override fun mkdir(path: String) = local.mkdir(real(path))
            override fun delete(path: String) = local.delete(real(path))
            override fun openOutput(path: String) = local.openOutput(real(path))
        }
        Files.delete(File(source, "broken").toPath())
        val operations = FileOperations(FileRepository(local, local, null, byScheme = mapOf("ftp" to server)))
        assertThrows(IOException::class.java) {
            runBlocking { operations.transfer(listOf(source.path), "ftp://host", move = true, Conflict.KeepBoth) {} }
        }
        assertTrue(Files.isSymbolicLink(File(source, "toFolder").toPath()))
        assertTrue(File(source, "real/a.txt").isFile)
    }
}
