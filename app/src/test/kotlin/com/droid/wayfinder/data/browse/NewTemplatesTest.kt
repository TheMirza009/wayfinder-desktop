// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.browse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Locale

class NewTemplatesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val writer = """
        [Desktop Entry]
        Name=LibreOffice Writer  ...
        Comment=Enter LibreOffice Writer filename:
        Comment[de]=Name der LibreOffice Writer-Datei eingeben:
        Type=Link
        URL=.source/soffice.odt
        Icon=libreoffice-oasis-text
    """.trimIndent()

    private fun folderWithWriter(): File {
        val dir = tmp.newFolder("templates")
        File(dir, ".source").mkdirs()
        File(dir, ".source/soffice.odt").writeText("odt")
        File(dir, "soffice.odt.desktop").writeText(writer)
        return dir
    }

    @Test
    fun parsesTheSystemLibreOfficeEntryWithARelativeUrl() {
        val dir = folderWithWriter()
        val t = NewTemplates.parseDesktop(writer, File(dir, "soffice.odt.desktop"), Locale.ENGLISH)
        assertNotNull(t)
        assertEquals("LibreOffice Writer", t!!.name)
        assertEquals("odt", t.ext)
        assertEquals("libreoffice-oasis-text", t.icon)
        assertEquals(File(dir, ".source/soffice.odt").path, t.source)
    }

    @Test
    fun localisedCommentWinsOverThePlainOne() {
        val dir = folderWithWriter()
        val t = NewTemplates.parseDesktop(writer, File(dir, "soffice.odt.desktop"), Locale.GERMAN)!!
        assertEquals("Name der LibreOffice Writer-Datei eingeben:", t.prompt)
    }

    @Test
    fun ignoresHiddenNonLinkAndMissingTargets() {
        val dir = folderWithWriter()
        val f = File(dir, "x.desktop")
        assertNull(NewTemplates.parseDesktop(writer.replace("Type=Link", "Type=Application"), f))
        assertNull(NewTemplates.parseDesktop(writer + "\nHidden=true", f))
        assertNull(NewTemplates.parseDesktop(writer.replace(".source/soffice.odt", ".source/missing.odt"), f))
        assertNull(NewTemplates.parseDesktop(writer.replace(".source/soffice.odt", ".source"), f))
    }

    @Test
    fun scanListsDesktopLinksAndPlainFilesFirstNameWinsAndSorted() {
        val first = folderWithWriter()
        File(first, "Notes.md").writeText("# n")
        File(first, ".hidden").writeText("x")
        val second = tmp.newFolder("second")
        File(second, "Notes.txt").writeText("duplicate name")
        val found = NewTemplates.scan(listOf(first, second), Locale.ENGLISH)
        assertEquals(listOf("LibreOffice Writer", "Notes"), found.map { it.name })
        assertEquals("md", found.last().ext)
    }

    @Test
    fun extensionIsAppendedUnlessAlreadyThere() {
        assertEquals("Letter.odt", NewTemplates.nameWithExtension("Letter", "odt"))
        assertEquals("Letter.ODT", NewTemplates.nameWithExtension("Letter.ODT", "odt"))
        assertEquals("v1.2.odt", NewTemplates.nameWithExtension("v1.2", "odt"))
        assertEquals("Letter", NewTemplates.nameWithExtension("Letter", ""))
        assertEquals("Untitled.odt", NewTemplates.defaultName("odt"))
    }

    @Test
    fun userDirsAndFolderOrder() {
        val dirs = "XDG_DESKTOP_DIR=\"\$HOME/Desktop\"\nXDG_TEMPLATES_DIR=\"\$HOME/Templates\"\n"
        assertEquals("/home/me/Templates", NewTemplates.xdgTemplatesDir(dirs, "/home/me"))
        assertNull(NewTemplates.xdgTemplatesDir(null, "/home/me"))
        val folders = NewTemplates.folders("/home/me", dirs, emptyMap()).map { it.path }
        assertEquals(listOf("/home/me/Templates", "/home/me/.local/share/templates", "/usr/local/share/templates", "/usr/share/templates"), folders)
    }

    @Test
    fun linkFileTextIsADesktopLink() {
        assertEquals("[Desktop Entry]\nType=Link\nName=Site\nURL=https://a.b\n", NewTemplates.linkFileText("Site", "https://a.b"))
    }
}
