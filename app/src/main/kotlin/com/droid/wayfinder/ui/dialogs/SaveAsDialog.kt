// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.dialogs

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.droid.wayfinder.data.benchmark.SaveTarget
import com.droid.wayfinder.platform.AppDirs
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.droid.wayfinder.ui.browser.label
import com.droid.wayfinder.ui.list.tint

// ── Control Panel ──────────────────────────────────────────────────────────
private val SAVE_DIALOG_WIDTH = 480.dp
private val SAVE_FOLDER_LIST_HEIGHT = 240.dp
private const val SAVE_CHIP_WHEEL_PX = 80f
private val SAVE_ROW_SHAPE = RoundedCornerShape(12.dp)
internal const val SAVE_NAME_TAG = "save_as_name"
internal const val SAVE_CONFIRM_TAG = "save_as_confirm"
internal const val SAVE_PATH_TAG = "save_as_path"

/** A row that scrolls sideways with the mouse wheel (a notch moves [SAVE_CHIP_WHEEL_PX]) and by dragging it. */
private fun Modifier.sidewaysScroll(state: ScrollState): Modifier = composed {
    val scope = rememberCoroutineScope()
    this
        .pointerInput(state) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type != PointerEventType.Scroll) continue
                    val delta = event.changes.firstOrNull()?.scrollDelta ?: continue
                    val notches = if (delta.y != 0f) delta.y else delta.x
                    event.changes.forEach { it.consume() }
                    scope.launch { state.scrollBy(notches * SAVE_CHIP_WHEEL_PX) }
                }
            }
        }
        .draggable(rememberDraggableState { state.dispatchRawDelta(-it) }, Orientation.Horizontal)
}

/**
 * Wayfinder's own "Save as" dialog. The user picks a local folder (place chips, parent, subfolders, New folder) and a
 * name, and [bytes] are written there. A path typed into the name field works too. Asks before replacing a file. The
 * dialog never closes itself: [onSaved] (with the written file) or [onDismiss] does.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SaveAsDialog(
    title: String,
    suggestedName: String,
    bytes: ByteArray,
    startFolder: File,
    places: List<File>,
    onSaved: (File) -> Unit,
    onDismiss: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val placesScroll = rememberScrollState()
    var folder by remember { mutableStateOf(startFolder) }
    var name by remember { mutableStateOf(TextFieldValue(suggestedName, TextRange(0, suggestedName.substringBeforeLast('.').length))) }
    var problem by remember { mutableStateOf<String?>(null) }
    var replacing by remember { mutableStateOf<File?>(null) }
    var saving by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    val subfolders by produceState<List<File>?>(null, folder) {
        value = null
        value = withContext(Dispatchers.IO) { SaveTarget.subfolders(folder) }
    }
    val shownPlaces by produceState(emptyList<File>(), places) { value = withContext(Dispatchers.IO) { places.filter { it.isDirectory } } }
    val nameProblem = SaveTarget.nameProblem(name.text)
    val hint = problem ?: replacing?.let { "“${it.name}” already exists. Replace it?" } ?: nameProblem
    val focus = remember { FocusRequester() }
    // At first and again after the New folder name dialog closes, so Enter saves without a click.
    LaunchedEffect(naming) { if (!naming) focus.requestFocus() }

    fun open(next: File) {
        folder = next
        problem = null
        replacing = null
    }

    fun changeName(value: TextFieldValue) {
        if (value.text != name.text) {
            problem = null
            replacing = null
        }
        name = value
    }

    fun save() {
        if (nameProblem != null || saving) return
        val target = SaveTarget.resolve(folder, name.text)
        saving = true
        scope.launch {
            val result = withContext(Dispatchers.IO) { SaveTarget.save(target, bytes, replace = replacing == target) }
            saving = false
            when (result) {
                SaveTarget.Result.Saved -> onSaved(target)
                SaveTarget.Result.Exists -> replacing = target
                is SaveTarget.Result.Failed -> problem = result.message
            }
        }
    }

    fun createFolder(typed: String) {
        naming = false
        SaveTarget.nameProblem(typed)?.let {
            problem = it
            return
        }
        val target = SaveTarget.resolve(folder, typed)
        scope.launch {
            val failure = withContext(Dispatchers.IO) { SaveTarget.createFolder(target) }
            if (failure == null) open(target) else problem = failure
        }
    }

    fun onKey(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        when {
            event.isAltPressed && event.key == Key.DirectionUp -> folder.parentFile?.let(::open)
            event.isCtrlPressed && event.isShiftPressed && event.key == Key.N -> naming = true
            else -> return false
        }
        return true
    }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp, modifier = Modifier.width(SAVE_DIALOG_WIDTH)) {
            Column(Modifier.onPreviewKeyEvent(::onKey).padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp)) {
                // HEADER
                Text(title, style = MaterialTheme.typography.headlineSmall)
                // PLACES
                Row(
                    Modifier.fillMaxWidth().padding(top = 16.dp).sidewaysScroll(placesScroll).horizontalScroll(placesScroll),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    shownPlaces.forEach { place ->
                        FilterChip(
                            selected = place == folder,
                            onClick = { open(place) },
                            label = { Text(if (place == AppDirs.home) "Home" else place.name) },
                        )
                    }
                }
                // LOCATION
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { folder.parentFile?.let(::open) }, enabled = folder.parentFile != null) {
                        Icon(Icons.Outlined.ArrowUpward, "Parent folder")
                    }
                    Text(
                        folder.path, Modifier.weight(1f).testTag(SAVE_PATH_TAG),
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis,
                    )
                    IconButton(onClick = { naming = true }) { Icon(Icons.Outlined.CreateNewFolder, "New folder") }
                }
                // FOLDERS
                Surface(Modifier.fillMaxWidth().height(SAVE_FOLDER_LIST_HEIGHT), shape = SAVE_ROW_SHAPE, color = cs.surfaceContainerLow) {
                    val list = subfolders
                    if (list != null && list.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("No folders here", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        }
                    } else if (list != null) {
                        LazyColumn(Modifier.fillMaxSize().padding(4.dp)) {
                            items(list, key = { it.path }) { sub ->
                                Row(
                                    Modifier.fillMaxWidth().clip(SAVE_ROW_SHAPE).clickable { open(sub) }
                                        .heightIn(min = 40.dp).padding(horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(Icons.Outlined.Folder, null, tint = cs.primary)
                                    Text(sub.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                // NAME
                OutlinedTextField(
                    name, ::changeName, Modifier.fillMaxWidth().padding(top = 16.dp).focusRequester(focus).testTag(SAVE_NAME_TAG),
                    label = { Text("Name") },
                    singleLine = true,
                    isError = problem != null,
                    supportingText = if (hint != null) ({ Text(hint) }) else null,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                )
                // ACTION BUTTONS
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    TextButton(onClick = ::save, enabled = nameProblem == null && !saving, modifier = Modifier.testTag(SAVE_CONFIRM_TAG)) {
                        Text(if (replacing != null) "Replace" else "Save")
                    }
                }
            }
        }
    }
    // NEW FOLDER NAME
    if (naming) {
        NameDialog("New folder", "New folder", "Create", selectBase = false, onDismiss = { naming = false }, onConfirm = ::createFolder)
    }
}
