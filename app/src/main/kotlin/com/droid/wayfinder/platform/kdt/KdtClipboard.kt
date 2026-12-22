// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

@file:OptIn(ExperimentalComposeUiApi::class)

package com.droid.wayfinder.platform.kdt

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import com.droid.wayfinder.data.fs.FileUris
import com.droid.wayfinder.platform.FileClipboard
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.desktop.linux.DataSource
import org.jetbrains.desktop.linux.DataTransferContent
import org.jetbrains.desktop.linux.Event

/**
 * The Wayland clipboard in KDT mode. Files another app copies are fetched as soon as the clipboard changes, so
 * FileClipboard.read() stays synchronous (paste() reads it on the spot). Text is fetched when a text field pastes.
 * Loop thread only.
 */
internal object KdtClipboard {
    // ── Control Panel ──────────────────────────────────────────────────────
    const val GNOME = "x-special/gnome-copied-files"
    const val URI_LIST = "text/uri-list"
    /** Text formats, best first. Offered for copied text, and read in this order. */
    val TEXT = listOf("text/plain;charset=utf-8", "UTF8_STRING", "text/plain")
    /** An app that owns the clipboard but never answers must not hang a paste. */
    private const val REQUEST_TIMEOUT_MS = 2_000L

    // ── State ──────────────────────────────────────────────────────────────
    /** What Wayfinder offers while it owns the clipboard: format → its bytes, made when another app asks. */
    private var offered: Map<String, () -> ByteArray> = emptyMap()
    /** The files on the clipboard (Wayfinder's or another app's), or null. */
    @Volatile var files: FileClipboard.Files? = null
        private set
    private var nextSerial = 1
    /** Counts clipboard changes, so a slow fetch can't overwrite a newer one. */
    private var change = 0
    private val pending = HashMap<Int, CompletableDeferred<DataTransferContent?>>()

    // ── Writing ────────────────────────────────────────────────────────────

    /** Same formats as the X11 FileClipboard: GNOME's list, a URI list and, for one copied picture, the picture. */
    fun putFiles(paths: List<String>, cut: Boolean) {
        if (paths.isEmpty()) {
            putText("")
            return
        }
        val picture = if (cut) null else FileClipboard.pictureMime(paths)
        offer(buildMap {
            put(GNOME) { FileUris.gnomeCopied(paths, cut).toByteArray() }
            put(URI_LIST) { FileUris.uriList(paths).toByteArray() }
            if (picture != null) put(picture) { File(paths[0]).readBytes() }
        })
        files = FileClipboard.Files(paths, cut)
    }

    fun putText(text: String) {
        val bytes = text.toByteArray()
        offer(TEXT.associateWith { { bytes } })
        files = null
    }

    private fun offer(formats: Map<String, () -> ByteArray>) {
        offered = formats
        change++
        KdtHost.app.clipboardPut(formats.keys.toList())
    }

    /** ApplicationConfig.getDataTransferData for DataSource.Clipboard. */
    fun dataFor(mime: String): ByteArray? = offered[mime]?.invoke()

    /** Another app took the clipboard. */
    fun onCancelled() {
        offered = emptyMap()
    }

    // ── Reading ────────────────────────────────────────────────────────────

    /** The clipboard changed (or the window got the keyboard): fetch the files on it, if any. */
    fun onAvailable(event: Event.DataTransferAvailable) {
        if (event.dataSource != DataSource.Clipboard) return
        val ticket = ++change
        val mime = filesFormat(event.mimeTypes)
        if (mime == null) {
            files = null
            return
        }
        CoroutineScope(KdtMain).launch {
            val content = request(mime)
            if (ticket == change) files = content?.let { parseFiles(it.mimeType, it.data) }
        }
    }

    fun onData(event: Event.DataTransfer) {
        pending.remove(event.serial)?.complete(event.content)
    }

    suspend fun readText(): String? {
        val available = KdtHost.app.clipboardGetAvailableMimeTypes()
        val mime = TEXT.firstOrNull { it in available } ?: return null
        return request(mime)?.data?.decodeToString()
    }

    private suspend fun request(mime: String): DataTransferContent? {
        val serial = nextSerial++
        val answer = CompletableDeferred<DataTransferContent?>()
        pending[serial] = answer
        KdtHost.app.clipboardPaste(serial, listOf(mime))
        return withTimeoutOrNull(REQUEST_TIMEOUT_MS) { answer.await() }.also { pending.remove(serial) }
    }

    // ── Formats (pure) ─────────────────────────────────────────────────────

    fun filesFormat(mimes: List<String>): String? = when {
        GNOME in mimes -> GNOME
        URI_LIST in mimes -> URI_LIST
        else -> null
    }

    /** The same parsing as the X11 FileClipboard.read(). */
    fun parseFiles(mime: String, data: ByteArray): FileClipboard.Files? {
        val text = data.decodeToString()
        val found = when (mime) {
            GNOME -> FileClipboard.Files(FileUris.parse(text), text.startsWith("cut"))
            URI_LIST -> FileClipboard.Files(FileUris.parse(text), false)
            else -> return null
        }
        return found.takeIf { it.paths.isNotEmpty() }
    }

    // ── Compose ────────────────────────────────────────────────────────────

    /** The clipboard of Compose's text fields (search box, address bar, rename). Desktop clip entries wrap a Transferable. */
    val compose: Clipboard = object : Clipboard {
        override suspend fun getClipEntry(): ClipEntry? = readText()?.let { ClipEntry(StringSelection(it)) }

        override suspend fun setClipEntry(clipEntry: ClipEntry?) {
            val transferable = clipEntry?.nativeClipEntry as? Transferable
            val text = transferable?.takeIf { it.isDataFlavorSupported(DataFlavor.stringFlavor) }
                ?.getTransferData(DataFlavor.stringFlavor) as? String
            putText(text ?: "")
        }
    }
}
