// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import com.droid.wayfinder.data.fs.FileUris
import com.droid.wayfinder.platform.kdt.KdtClipboard
import com.droid.wayfinder.platform.kdt.KdtMode
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.SystemFlavorMap
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image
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
        if (KdtMode.active) return KdtClipboard.putFiles(paths, cut)
        runCatching {
            val content = if (paths.isEmpty()) StringSelection("") else FileTransferable(paths, cut, withPicture = !cut)
            Toolkit.getDefaultToolkit().systemClipboard.setContents(content, null)
        }
    }

    /** Puts [text] on the clipboard (a copied path, the benchmark report). */
    fun writeText(text: String) {
        if (KdtMode.active) return KdtClipboard.putText(text)
        runCatching { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null) }
    }

    /** The same formats, for files dragged out of the window. */
    fun transferable(paths: List<String>): Transferable = FileTransferable(paths, cut = false)

    /** What [write] puts on the clipboard for copied (not cut) [paths]. */
    internal fun picturePreview(paths: List<String>): Transferable = FileTransferable(paths, cut = false, withPicture = true)

    /** Files on the clipboard that still exist, or null. */
    fun read(): Files? {
        if (KdtMode.active) return KdtClipboard.files?.let { f -> f.copy(paths = f.paths.filter { File(it).exists() }) }?.takeIf { it.paths.isNotEmpty() }
        return runCatching {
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
    }

    /**
     * One copied picture also goes on the clipboard as an image, so clipboard managers can preview it and apps that
     * paste pixels get them. It is read only when something asks for it. Dragged files and cut files carry no picture.
     */
    internal fun pictureMime(paths: List<String>): String? =
        if (paths.size == 1) PICTURE_TYPES[paths[0].substringAfterLast('.', "").lowercase()] else null

    private fun isPicture(paths: List<String>) = pictureMime(paths) != null

    /** Picture file extensions and the format each goes on the clipboard as. */
    private val PICTURE_TYPES = mapOf("png" to "image/png", "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "gif" to "image/gif", "bmp" to "image/bmp", "webp" to "image/webp")

    /** The pixels of [file]; Skia reads what `ImageIO` can't, such as webp. */
    private fun readPicture(file: File): Any =
        ImageIO.read(file) ?: Image.makeFromEncoded(file.readBytes()).toComposeImageBitmap().toAwtImage()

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
            DataFlavor.imageFlavor -> if (flavor in flavors) readPicture(File(paths[0])) else throw UnsupportedFlavorException(flavor)
            else -> throw UnsupportedFlavorException(flavor)
        }
    }
}
