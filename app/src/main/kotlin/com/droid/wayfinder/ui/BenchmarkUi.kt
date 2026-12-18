// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.draw
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.droid.wayfinder.data.BenchmarkReport
import com.droid.wayfinder.platform.AppDirs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image as SkiaImage
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
                "Please leave the window alone until it finishes: it scrolls and moves the focus by itself.",
                style = MaterialTheme.typography.bodySmall,
                color = cs.inverseOnSurface.copy(alpha = 0.75f),
            )
        }
    }
}

// ── Results ────────────────────────────────────────────────────────────────

private const val IMAGE_NAME_STAMP = "yyyyMMdd-HHmmss"

/** The finished benchmark: score, machine and every scenario, with buttons to save it as an image or JSON. */
@Composable
internal fun BenchmarkResultDialog(vm: BrowserViewModel, report: BenchmarkReport, onDismiss: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    val stamp = SimpleDateFormat(IMAGE_NAME_STAMP, Locale.US).format(Date(report.startedAtMs))

    fun saveImage() {
        scope.launch {
            val png = withContext(Dispatchers.Default) {
                SkiaImage.makeFromBitmap(layer.toImageBitmap().asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)?.bytes
            } ?: return@launch vm.showToast("Couldn't make the image")
            saveBytes("wayfinder-benchmark-$stamp.png", png, vm)
        }
    }

    fun saveJson() {
        scope.launch { saveBytes("wayfinder-benchmark-$stamp.json", report.toJson().toByteArray(), vm) }
    }

    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp, modifier = Modifier.width(680.dp)) {
            Column {
                // REPORT: this part is what "Save as image" captures
                Column(Modifier.weight(1f, fill = false).heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
                    Column(
                        Modifier
                            .drawWithContent {
                                layer.record { this@drawWithContent.drawContent() }
                                drawLayer(layer)
                            }
                            .background(cs.surfaceContainerHigh)
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        // HEADER
                        Text("Wayfinder benchmark", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Version ${report.appVersion}  ·  ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(report.startedAtMs))}  ·  took ${report.durationMs / 1000} s",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        )
                        // SCORE
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("${report.score}", fontSize = 56.sp, fontWeight = FontWeight.Bold, color = cs.primary)
                            Column(Modifier.padding(bottom = 10.dp)) {
                                Text(report.verdict, style = MaterialTheme.typography.titleMedium)
                                Text("smoothness score, out of 100", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                        // MACHINE
                        Text(
                            "${report.system}  ·  ${report.java}\n${report.cpuThreads} CPU threads  ·  ${report.maxHeapMb} MB heap limit",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        )
                        HorizontalDivider(color = cs.outlineVariant)
                        // SCENARIOS
                        Row(Modifier.fillMaxWidth()) {
                            Text("Scenario", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                            Text("Result", Modifier.width(300.dp), style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                        }
                        report.scenarios.forEach { scenario ->
                            val frames = scenario.frames
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(scenario.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    when {
                                        frames != null -> "%.0f fps  ·  p95 %.1f ms  ·  worst %.0f ms  ·  %.1f missed/s".format(frames.fps, frames.p95Ms, frames.longestMs, frames.missesPerSecond)
                                        scenario.workMs != null -> "%.2f ms".format(scenario.workMs)
                                        else -> scenario.note
                                    },
                                    Modifier.width(300.dp),
                                    style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                        Text(
                            "Missed frames are counted at 60 Hz. Timed work is the median of 9 runs on a generated folder of 3,000 empty files.",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        )
                    }
                }
                // ACTION BUTTONS
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    OutlinedButton(onClick = ::saveImage) { Text("Save as image") }
                    OutlinedButton(onClick = ::saveJson) { Text("Save as JSON") }
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
}

/** Asks where to save [name] (starting in Downloads), writes [bytes] there and says so in a toast. */
private suspend fun saveBytes(name: String, bytes: ByteArray, vm: BrowserViewModel) {
    val downloads = File(AppDirs.home, "Downloads").takeIf { it.isDirectory } ?: AppDirs.home
    val chosen = FileDialog(null as Frame?, "Save benchmark", FileDialog.SAVE).apply {
        directory = downloads.path
        file = name
        isVisible = true
    }.let { dialog -> dialog.file?.let { File(dialog.directory, it) } } ?: return
    runCatching { withContext(Dispatchers.IO) { chosen.writeBytes(bytes) } }
        .onSuccess { vm.showToast("Saved ${chosen.path}") }
        .onFailure { vm.showToast("Couldn't save: ${it.message}") }
}
