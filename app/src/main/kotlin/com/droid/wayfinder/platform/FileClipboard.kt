// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import com.droid.wayfinder.data.fs.FileUris
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.SystemFlavorMap
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File
import java.io.InputStream
import javax.imageio.ImageIO

/** Exchanges copied/cut files with other file managers through the system clipboard. */
object FileClipboard {
    data class Files(val paths: List<String>, val cut: Boolean)

    private val gnome = DataFlavor("x-special/gnome-copied-files;class=java.io.InputStream")
    private val uriList = DataFlavor("text/uri-list;class=java.io.InputStream")

    init {
        // Java offers every "text/*" flavor as plain text as well (UTF8_STRING, STRING, text/plain), so a receiver
        // that prefers text pasted "file:///path" instead of the file. Mapping the GNOME flavor to its one native
        // format keeps it out of the text formats. The file list flavor below is what Java sends as text/uri-list.
        (SystemFlavorMap.getDefaultFlavorMap() as SystemFlavorMap).setNativesForFlavor(gnome, arrayOf("x-special/gnome-copied-files"))
    }

    /** Replaces the clipboard with [paths]; an empty list clears older files so they are not pasted later. */
    fun write(paths: List<String>, cut: Boolean) {
        runCatching {
            val content = if (paths.isEmpty()) StringSelection("") else FileTransferable(paths, cut, withPicture = !cut)
            Toolkit.getDefaultToolkit().systemClipboard.setContents(content, null)
        }
    }

    /** The same formats, for files dragged out of the window. */
    fun transferable(paths: List<String>): Transferable = FileTransferable(paths, cut = false)

    /** What [write] puts on the clipboard for copied (not cut) [paths]. */
    internal fun picturePreview(paths: List<String>): Transferable = FileTransferable(paths, cut = false, withPicture = true)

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

    /**
     * One copied picture also goes on the clipboard as an image, so clipboard managers can preview it and apps that
     * paste pixels get them. It is read only when something asks for it. Dragged files and cut files carry no picture.
     */
    private fun isPicture(paths: List<String>) =
        paths.size == 1 && paths[0].substringAfterLast('.', "").lowercase() in PICTURE_EXTENSIONS

    private val PICTURE_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "bmp")

    private class FileTransferable(
        private val paths: List<String>,
        private val cut: Boolean,
        private val withPicture: Boolean = false,
    ) : Transferable {
        private val flavors =
            if (withPicture && isPicture(paths)) arrayOf(gnome, DataFlavor.javaFileListFlavor, DataFlavor.imageFlavor)
            else arrayOf(gnome, DataFlavor.javaFileListFlavor)

        override fun getTransferDataFlavors() = flavors
        override fun isDataFlavorSupported(flavor: DataFlavor) = flavor in flavors
        override fun getTransferData(flavor: DataFlavor): Any = when (flavor) {
            gnome -> FileUris.gnomeCopied(paths, cut).byteInputStream()
            DataFlavor.javaFileListFlavor -> paths.map(::File)
            DataFlavor.imageFlavor -> if (flavor in flavors) ImageIO.read(File(paths[0])) ?: throw UnsupportedFlavorException(flavor) else throw UnsupportedFlavorException(flavor)
            else -> throw UnsupportedFlavorException(flavor)
        }
    }
}
