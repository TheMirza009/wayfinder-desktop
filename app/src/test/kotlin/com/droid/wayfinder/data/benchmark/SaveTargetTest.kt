// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.benchmark

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SaveTargetTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun resolvesPlainRelativeAndAbsoluteNames() {
        val folder = tmp.newFolder("base")
        assertEquals(File(folder, "a.json"), SaveTarget.resolve(folder, " a.json "))
        assertEquals(File(folder, "sub/a.json"), SaveTarget.resolve(folder, "sub/a.json"))
        assertEquals(File(tmp.root, "a.json"), SaveTarget.resolve(folder, "../a.json"))
        assertEquals(File("/x/a.json"), SaveTarget.resolve(folder, "/x/a.json"))
    }

    @Test fun rejectsNamesThatCantBeFiles() {
        listOf("", "   ", "sub/", ".", "..", "sub/..", "a\u0000b", "x".repeat(256)).forEach {
            assertNotNull("should reject \"$it\"", SaveTarget.nameProblem(it))
        }
        listOf("a.json", "sub/a.png", "/tmp/a", "x".repeat(255)).forEach {
            assertNull("should accept \"$it\"", SaveTarget.nameProblem(it))
        }
    }

    @Test fun findsProblemsOnDisk() {
        val folder = tmp.newFolder("base")
        File(folder, "dir").mkdir()
        assertNotNull(SaveTarget.targetProblem(File(folder, "missing/a.json")))
        assertNotNull(SaveTarget.targetProblem(File(folder, "dir")))
        assertNull(SaveTarget.targetProblem(File(folder, "a.json")))
    }

    @Test fun refusesAReadOnlyFolder() {
        val folder = tmp.newFolder("locked").apply { setWritable(false) }
        assumeFalse("running as root", folder.canWrite())
        assertNotNull(SaveTarget.targetProblem(File(folder, "a.json")))
        folder.setWritable(true)
    }

    @Test fun savesAsksAndReplaces() {
        val target = File(tmp.root, "a.json")
        assertEquals(SaveTarget.Result.Saved, SaveTarget.save(target, "one".toByteArray(), replace = false))
        assertEquals("one", target.readText())
        assertEquals(SaveTarget.Result.Exists, SaveTarget.save(target, "two".toByteArray(), replace = false))
        assertEquals("one", target.readText())
        assertEquals(SaveTarget.Result.Saved, SaveTarget.save(target, "two".toByteArray(), replace = true))
        assertEquals("two", target.readText())
    }

    @Test fun makesAFolderOnce() {
        val target = File(tmp.root, "New folder")
        assertNull(SaveTarget.createFolder(target))
        assertTrue(target.isDirectory)
        assertNotNull(SaveTarget.createFolder(target))
        assertNotNull(SaveTarget.createFolder(File(tmp.root, "missing/inner")))
    }

    @Test fun listsVisibleSubfoldersInNaturalOrder() {
        val folder = tmp.newFolder("base")
        listOf("a10", "a2", ".hidden", "B").forEach { File(folder, it).mkdir() }
        File(folder, "file.txt").createNewFile()
        assertEquals(listOf("a2", "a10", "B"), SaveTarget.subfolders(folder).map { it.name })
    }
}
