// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.benchmark

import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.draw
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.droid.wayfinder.data.benchmark.BenchmarkReport
import com.droid.wayfinder.data.benchmark.Grade
import com.droid.wayfinder.data.benchmark.Grading
import com.droid.wayfinder.platform.AppDirs
import com.droid.wayfinder.platform.FileClipboard
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Surface as SkiaSurface
import org.jetbrains.skia.Image as SkiaImage
import com.droid.wayfinder.ui.browser.AppState
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.dialogs.SaveAsDialog
import com.droid.wayfinder.ui.list.icon
import com.droid.wayfinder.ui.list.tint

// ── Running ────────────────────────────────────────────────────────────────

/**
 * Runs the benchmark while [AppState.benchmark] is set, and shows a card at the bottom of the window with the current
 * step and a Cancel button. The list stays visible behind it: it is what is being measured.
 */
@Composable
internal fun BenchmarkRunning(vm: BrowserViewModel, s: AppState, modifier: Modifier = Modifier) {
    val progress = s.benchmark
    val running = progress != null
    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        try {
            vm.finishBenchmark(runAppBenchmark(vm, vm::updateBenchmark))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            vm.cancelBenchmark()
            vm.showToast("Benchmark failed: ${e.message ?: e.javaClass.simpleName}")
        }
    }
    if (progress == null) return
    val cs = MaterialTheme.colorScheme
    // RUNNING CARD
    Surface(
        modifier.padding(bottom = 56.dp).widthIn(max = 420.dp).fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = cs.inverseSurface,
        contentColor = cs.inverseOnSurface,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Benchmark running", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${progress.title}  ·  step ${progress.step.coerceAtLeast(1)} of ${progress.steps}",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                TextButton(onClick = vm::cancelBenchmark) { Text("Cancel", color = cs.inversePrimary) }
            }
            LinearProgressIndicator(
                progress = { progress.step.toFloat() / progress.steps },
                modifier = Modifier.fillMaxWidth(),
                color = cs.inversePrimary,
                trackColor = cs.inverseOnSurface.copy(alpha = 0.2f),
            )
            Text(
                "Please leave the window alone until it finishes: it opens, scrolls and resizes things by itself.",
                style = MaterialTheme.typography.bodySmall,
                color = cs.inverseOnSurface.copy(alpha = 0.75f),
            )
        }
    }
}

// ── Results ────────────────────────────────────────────────────────────────

private const val IMAGE_NAME_STAMP = "yyyyMMdd-HHmmss"

/** What a save button produced and the save dialog will write. */
private class PendingSave(val name: String, val bytes: ByteArray)

// ── Control Panel (results) ────────────────────────────────────────────────
private val RESULT_DIALOG_WIDTH = 720.dp
/** The dialog may take this share of the window's height; only a window shorter than the report scrolls. */
private const val RESULT_HEIGHT_SHARE = 0.92f
private val SCORE_RING_SIZE = 104.dp
private val SCORE_RING_STROKE = 10.dp
private val ROW_BAR_WIDTH = 120.dp
private val ROW_BAR_HEIGHT = 6.dp
private val VALUE_WIDTH = 56.dp
private val ENGINE_VALUE_WIDTH = 72.dp
private val COLUMN_GAP = 12.dp
/** The note of a scenario without frames spans the bar and the four value columns. */
private val MOTION_VALUES_WIDTH = ROW_BAR_WIDTH + VALUE_WIDTH * 4 + COLUMN_GAP * 4
/** The copy button in the header: smaller and fainter than a standard icon button, so it stays out of the way. */
private val COPY_BUTTON_SIZE = 32.dp
private val COPY_ICON_SIZE = 18.dp
private const val COPY_ICON_ALPHA = 0.6f
private val CHIP_SHAPE = RoundedCornerShape(8.dp)
private const val TARGET_FPS = 60.0

// Ring and bar colour for a grade.
private fun ColorScheme.accentFor(grade: Grade): Color = when (grade) {
    Grade.Good -> primary
    Grade.Fair -> tertiary
    Grade.Poor -> error
}

// Chip background and text colour for a grade.
private fun ColorScheme.chipFor(grade: Grade): Pair<Color, Color> = when (grade) {
    Grade.Good -> primaryContainer to onPrimaryContainer
    Grade.Fair -> tertiaryContainer to onTertiaryContainer
    Grade.Poor -> errorContainer to onErrorContainer
}

/** The finished benchmark: score ring, engine and motion results, device, and buttons to save it as an image or JSON. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BenchmarkResultDialog(vm: BrowserViewModel, report: BenchmarkReport, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val headerLayer = rememberGraphicsLayer()
    val bodyLayer = rememberGraphicsLayer()
    val windowHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    val stamp = SimpleDateFormat(IMAGE_NAME_STAMP, Locale.US).format(Date(report.startedAtMs))
    val home = AppDirs.home
    val places = remember { (listOf(home) + vm.state.value.pins.map(::File)).distinct() }
    var pending by remember { mutableStateOf<PendingSave?>(null) }
    var deviceOpen by remember { mutableStateOf(false) }
    val engine = report.scenarios.filter { it.workMs != null }
    val motion = report.scenarios.filter { it.workMs == null }
    val (verdictBackground, verdictText) = cs.chipFor(report.grade)

    fun saveImage() {
        scope.launch {
            try {
                // Read the layers on the UI thread, where they are recorded; only the stitching and PNG encoding move off it.
                val header = headerLayer.toImageBitmap().asSkiaBitmap()
                val body = bodyLayer.toImageBitmap().asSkiaBitmap()
                val png = withContext(Dispatchers.Default) {
                    val surface = SkiaSurface.makeRasterN32Premul(maxOf(header.width, body.width), header.height + body.height)
                    surface.canvas.drawImage(SkiaImage.makeFromBitmap(header), 0f, 0f)
                    surface.canvas.drawImage(SkiaImage.makeFromBitmap(body), 0f, header.height.toFloat())
                    surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)?.bytes
                }
                if (png == null) vm.showToast("Couldn't make the image") else pending = PendingSave("wayfinder-benchmark-$stamp.png", png)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                vm.showToast("Couldn't make the image: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun copyReport() {
        FileClipboard.writeText(report.toJson())
        vm.showToast("Copied the benchmark results")
    }

    fun onSaved(file: File) {
        pending = null
        vm.showToast("Saved ${file.path}")
    }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp,
            modifier = Modifier.width(RESULT_DIALOG_WIDTH).heightIn(max = windowHeight * RESULT_HEIGHT_SHARE),
        ) {
            Column {
                // HEADER: stays in place while the report scrolls; captured by "Save as image" too (the copy button is not)
                Box {
                Column(
                    Modifier
                        .drawWithContent {
                            headerLayer.record { this@drawWithContent.drawContent() }
                            drawLayer(headerLayer)
                        }
                        .background(cs.surfaceContainerHigh)
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("Wayfinder benchmark", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Version ${report.appVersion}  ·  ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(report.startedAtMs))}  ·  took ${report.durationMs / 1000} s",
                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                    )
                    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(COLUMN_GAP)) {
                        // SCORE
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            Box(Modifier.size(SCORE_RING_SIZE), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(
                                    progress = { report.score / 100f },
                                    modifier = Modifier.fillMaxSize(),
                                    color = cs.accentFor(report.grade),
                                    strokeWidth = SCORE_RING_STROKE,
                                    trackColor = cs.surfaceVariant,
                                )
                                Text("${report.score}", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(shape = CHIP_SHAPE, color = verdictBackground) {
                                    Text(report.verdict, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelLarge, color = verdictText)
                                }
                                Text("Smoothness score, out of 100", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                        // DEVICE
                        Row(
                            Modifier.fillMaxWidth().clip(CHIP_SHAPE).clickable { deviceOpen = !deviceOpen }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Device", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "${report.system}  ·  ${report.cpuThreads} CPU threads", Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Icon(
                                if (deviceOpen) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                if (deviceOpen) "Hide device details" else "Show device details",
                                tint = cs.onSurfaceVariant,
                            )
                        }
                        if (deviceOpen) {
                            Text("${report.java}\n${report.maxHeapMb} MB heap limit", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        }
                    }
                }
                // COPY
                Box(Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 16.dp)) {
                    TooltipBox(
                        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                        tooltip = { PlainTooltip { Text("Copy results") } },
                        state = rememberTooltipState(),
                    ) {
                        IconButton(onClick = ::copyReport, modifier = Modifier.size(COPY_BUTTON_SIZE)) {
                            Icon(
                                Icons.Outlined.ContentCopy, "Copy results",
                                Modifier.size(COPY_ICON_SIZE), tint = cs.onSurfaceVariant.copy(alpha = COPY_ICON_ALPHA),
                            )
                        }
                    }
                }
                }
                HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = cs.outlineVariant)
                // REPORT: scrolls only when the window is too short; captured by "Save as image"
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Column(
                        Modifier
                            .drawWithContent {
                                bodyLayer.record { this@drawWithContent.drawContent() }
                                drawLayer(bodyLayer)
                            }
                            .background(cs.surfaceContainerHigh)
                            .fillMaxWidth()
                            .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(COLUMN_GAP),
                    ) {
                        // ENGINE
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP)) {
                            Text("Engine", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Text("Time", Modifier.width(ENGINE_VALUE_WIDTH), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.End)
                        }
                        engine.forEach { scenario ->
                            val ms = scenario.workMs ?: 0.0
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP)) {
                                Text(scenario.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                LinearProgressIndicator(
                                    progress = { (ms / scenario.limits.fairMs).toFloat().coerceIn(0f, 1f) },
                                    modifier = Modifier.width(ROW_BAR_WIDTH).height(ROW_BAR_HEIGHT),
                                    color = cs.accentFor(Grading.work(ms, scenario.limits)),
                                    trackColor = cs.surfaceVariant,
                                    gapSize = 0.dp,
                                    drawStopIndicator = {},
                                )
                                Text("%.2f ms".format(ms), Modifier.width(ENGINE_VALUE_WIDTH), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, textAlign = TextAlign.End)
                            }
                        }
                        HorizontalDivider(color = cs.outlineVariant)
                        // MOTION AND INPUT
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP)) {
                            Text("Motion and input", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                            Text("fps", Modifier.width(ROW_BAR_WIDTH + COLUMN_GAP + VALUE_WIDTH), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.End)
                            Text("p95 ms", Modifier.width(VALUE_WIDTH), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.End)
                            Text("worst", Modifier.width(VALUE_WIDTH), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.End)
                            Text("missed/s", Modifier.width(VALUE_WIDTH), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.End)
                        }
                        motion.forEach { scenario ->
                            val frames = scenario.frames
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(COLUMN_GAP)) {
                                Text(scenario.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                if (frames == null) {
                                    Text(scenario.note, Modifier.width(MOTION_VALUES_WIDTH), style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                                } else {
                                    val grade = Grading.misses(frames.missesPerSecond)
                                    val (missBackground, missText) = cs.chipFor(grade)
                                    LinearProgressIndicator(
                                        progress = { (frames.fps / TARGET_FPS).toFloat().coerceIn(0f, 1f) },
                                        modifier = Modifier.width(ROW_BAR_WIDTH).height(ROW_BAR_HEIGHT),
                                        color = cs.accentFor(grade),
                                        trackColor = cs.surfaceVariant,
                                        gapSize = 0.dp,
                                        drawStopIndicator = {},
                                    )
                                    Text("%.0f".format(frames.fps), Modifier.width(VALUE_WIDTH), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, textAlign = TextAlign.End)
                                    Text("%.1f".format(frames.p95Ms), Modifier.width(VALUE_WIDTH), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, textAlign = TextAlign.End)
                                    Text("%.0f".format(frames.longestMs), Modifier.width(VALUE_WIDTH), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, textAlign = TextAlign.End)
                                    Box(Modifier.width(VALUE_WIDTH), contentAlignment = Alignment.CenterEnd) {
                                        Surface(shape = CHIP_SHAPE, color = missBackground) {
                                            Text("%.1f".format(frames.missesPerSecond), Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelMedium, color = missText)
                                        }
                                    }
                                }
                            }
                        }
                        // FOOTER
                        Text(
                            "Missed frames are counted at 60 Hz; p95 and worst are frame times in ms. Timed work is the median of 9 runs (5 for opening the folder) on a generated folder of 3,000 empty files; engine bars are full at the limit of a fair result.",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        )
                    }
                }
                // ACTION BUTTONS
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    OutlinedButton(onClick = ::saveImage) { Text("Save as image") }
                    OutlinedButton(onClick = { pending = PendingSave("wayfinder-benchmark-$stamp.json", report.toJson().toByteArray()) }) { Text("Save as JSON") }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
    // SAVE AS
    pending?.let { save ->
        SaveAsDialog(
            title = "Save benchmark",
            suggestedName = save.name,
            bytes = save.bytes,
            startFolder = File(home, "Downloads").takeIf { it.isDirectory } ?: home,
            places = places,
            onSaved = ::onSaved,
            onDismiss = { pending = null },
        )
    }
}
