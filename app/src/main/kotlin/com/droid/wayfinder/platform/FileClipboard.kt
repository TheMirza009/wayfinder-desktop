// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import com.droid.wayfinder.data.FileUris
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File
import java.io.InputStream

/** Exchanges copied/cut files with other file managers through the system clipboard. */
object FileClipboard {
    data class Files(val paths: List<String>, val cut: Boolean)

    private val gnome = DataFlavor("x-special/gnome-copied-files;class=java.io.InputStream")
    private val uriList = DataFlavor("text/uri-list;class=java.io.InputStream")

    /** Replaces the clipboard with [paths]; an empty list clears older files so they are not pasted later. */
    fun write(paths: List<String>, cut: Boolean) {
        runCatching {
            val content = if (paths.isEmpty()) StringSelection("") else FileTransferable(paths, cut)
            Toolkit.getDefaultToolkit().systemClipboard.setContents(content, null)
        }
    }

    /** The same formats, for files dragged out of the window. */
    fun transferable(paths: List<String>): Transferable = FileTransferable(paths, cut = false)

    /** Files on the clipboard that still exist, or null. */
    fun read(): Files? = runCatching {
        val content = Toolkit.getDefaultToolkit().systemClipboard.getContents(null) ?: return null
        fun text(flavor: DataFlavor) = (content.getTransferData(flavor) as InputStream).use { it.readBytes().decodeToString() }
        val found = when {
            content.isDataFlavorSupported(gnome) -> text(gnome).let { Files(FileUris.parse(it), it.startsWith("cut")) }
            content.isDataFlavorSupported(uriList) -> Files(FileUris.parse(text(uriList)), false)
            content.isDataFlavorSupported(DataFlavor.javaFileListFlavor) ->
                Files((content.getTransferData(DataFlavor.javaFileListFlavor) as List<*>).map { (it as File).path }, false)
            else -> return null
        }
        found.copy(paths = found.paths.filter { File(it).exists() }).takeIf { it.paths.isNotEmpty() }
    }.getOrNull()

    private class FileTransferable(private val paths: List<String>, private val cut: Boolean) : Transferable {
        override fun getTransferDataFlavors() = arrayOf(gnome, uriList, DataFlavor.javaFileListFlavor)
        override fun isDataFlavorSupported(flavor: DataFlavor) = flavor in transferDataFlavors
        override fun getTransferData(flavor: DataFlavor): Any = when (flavor) {
            gnome -> FileUris.gnomeCopied(paths, cut).byteInputStream()
            uriList -> FileUris.uriList(paths).byteInputStream()
            DataFlavor.javaFileListFlavor -> paths.map(::File)
            else -> throw UnsupportedFlavorException(flavor)
        }
    }
}
