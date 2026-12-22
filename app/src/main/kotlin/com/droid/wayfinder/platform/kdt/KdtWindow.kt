// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

@file:OptIn(InternalComposeUiApi::class, ExperimentalComposeUiApi::class)

package com.droid.wayfinder.platform.kdt

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeCanvas
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isBackPressed
import androidx.compose.ui.input.pointer.isForwardPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.FrameRecomposer
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.scene.ComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.droid.wayfinder.data.fs.FileUris
import com.droid.wayfinder.platform.BackDispatcher
import com.droid.wayfinder.platform.Trace
import com.droid.wayfinder.ui.chrome.WindowActions
import com.droid.wayfinder.ui.chrome.WindowControls
import com.droid.wayfinder.ui.list.DragController
import java.awt.Cursor
import java.awt.event.KeyEvent as AwtKeyEvent
import java.lang.invoke.MethodHandle
import java.lang.invoke.MethodHandles
import java.lang.invoke.MethodType
import org.jetbrains.desktop.linux.*
import org.jetbrains.skia.BackendRenderTarget
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.DirectContext
import org.jetbrains.skia.FilterBlurMode
import org.jetbrains.skia.FramebufferFormat
import org.jetbrains.skia.GLAssembledInterface
import org.jetbrains.skia.MaskFilter
import org.jetbrains.skia.Paint
import org.jetbrains.skia.PaintMode
import org.jetbrains.skia.RRect
import org.jetbrains.skia.Surface
import org.jetbrains.skia.SurfaceColorFormat
import org.jetbrains.skia.SurfaceOrigin
import org.jetbrains.skia.impl.use
import kotlin.math.roundToInt
import org.jetbrains.skia.makeGLWithInterface

/**
 * One Wayfinder window in KDT mode: a native Wayland surface that Skia draws on with EGL, running its own Compose
 * scene. KdtHost creates it and routes its events here. Loop thread only.
 */
class KdtWindow internal constructor(
    private val app: Application,
    val id: WindowId,
    width: Int,
    height: Int,
    private val onClosed: (KdtWindow) -> Unit,
) {
    // ── Fields ─────────────────────────────────────────────────────────────
    /** Escape that nothing in the window used goes back, as the AWT window's onKeyEvent does (Main.kt). */
    val back = BackDispatcher()

    /** This window's DragController, from AppRoot through LocalDragBinder: drops from other apps land on its targets. */
    var drag: DragController? = null

    /** Shown where Compose hasn't drawn yet (ARGB). Main.kt sets it from the theme. */
    var background: Int = DEFAULT_BACKGROUND

    private val native: Window = app.createWindow(
        WindowParams(
            windowId = id,
            appId = "wayfinder", // matches wayfinder.desktop (packaging/install.sh), like the X11 window class
            title = "Wayfinder",
            size = LogicalSize.makeWH(width, height),
            renderingMode = RenderingMode.EGL,
            // Wayfinder's tab bar is the title bar. A desktop that never lets apps draw it (Hyprland) says so in onConfigure.
            preferClientSideDecoration = true,
            clientSideDecorationFrame = WindowFrame(
                WindowFrame.Padding.withAll(LogicalPixelsInt(FRAME_MARGIN)),
                WindowFrame.ResizerThickness.withAll(LogicalPixelsInt(RESIZE_GRAB)),
            ),
        ),
    )
    private val info = Info()
    private var scale = 1.0
    @Volatile private var dirty = true
    private var closed = false
    private var shown = false

    private var gl: DirectContext? = null
    private var target: BackendRenderTarget? = null
    private var surface: Surface? = null
    private var surfaceSize = IntSize.Zero

    /** The transparent margin around the window (logical px): [FRAME_MARGIN], or 0 while maximised or framed by the desktop. */
    private var margin = 0

    /** What the title bar shows and does; null while the desktop draws the title bar. */
    var controls by mutableStateOf<WindowControls?>(null)
        private set

    /** The newest press: the desktop only starts a move, a resize or its menu for a press it knows. */
    private var press: Event.MouseDown? = null
    private var edge: WindowResizeEdge? = null
    private var icon: PointerShape = PointerShape.Default
    private var pointer = Offset.Zero
    private var buttons = PointerButtons()
    private val keySource = object : java.awt.Component() {}

    private val lifecycleOwner = object : LifecycleOwner {
        val registry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = registry
    }
    private val platform = object : PlatformContext.Empty() {
        override val windowInfo: WindowInfo get() = info
        override val inputModeManager: InputModeManager = object : InputModeManager {
            override var inputMode by mutableStateOf(InputMode.Keyboard)
            override fun requestInputMode(inputMode: InputMode): Boolean {
                this.inputMode = inputMode
                return true
            }
        }
        override val clipboard: Clipboard get() = KdtClipboard.compose
        override fun setPointerIcon(pointerIcon: PointerIcon) {
            icon = pointerShape(pointerIcon)
            if (edge == null) native.setPointerShape(icon)
        }
    }
    private val recomposer = FrameRecomposer(KdtMain) { }
    private val scene: ComposeScene

    init {
        info.containerSize = IntSize(width, height)
        lifecycleOwner.registry.currentState = Lifecycle.State.RESUMED
        scene = CanvasLayersComposeScene(
            recomposer, Density(scale.toFloat()), LayoutDirection.Ltr, IntSize(width, height), platform,
            { dirty = true }, { dirty = true },
        )
    }

    private class Info : WindowInfo {
        override var isWindowFocused by mutableStateOf(true)
        override var keyboardModifiers by mutableStateOf(PointerKeyboardModifiers())
        override var containerSize by mutableStateOf(IntSize.Zero)
    }

    internal fun setContent(content: @Composable (KdtWindow) -> Unit) {
        scene.setContent { CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner) { content(this) } }
    }

    // ── Drawing ────────────────────────────────────────────────────────────

    /** Runs one Compose frame per compositor frame callback; draws only when something changed. True = drew. */
    internal fun draw(event: Event.WindowDraw): Boolean {
        if (closed) return false
        val full = IntSize(event.size.width.rawPhysical, event.size.height.rawPhysical)
        val inset = (margin * scale).roundToInt()
        val size = IntSize(full.width - 2 * inset, full.height - 2 * inset)
        if (scene.size != size) {
            scene.size = size
            info.containerSize = size
            dirty = true
        }
        recomposer.performFrame(System.nanoTime())
        if (!dirty && !scene.hasPendingDraw && !scene.hasPendingMeasureOrLayout) return false
        dirty = false
        // KDT's EGL context is current during this callback. Skia's own GL loader can't find it: use KDT's.
        val context = gl ?: app.getEglProcFunc()!!.let { proc ->
            GLAssembledInterface.createFromNativePointers(ctxPtr = proc.ctxPtr, fPtr = proc.fPtr).use { DirectContext.makeGLWithInterface(it) }
        }.also { gl = it }
        if (surface == null || surfaceSize != full) {
            surface?.close()
            target?.close()
            target = BackendRenderTarget.makeGL(full.width, full.height, 1, 8, 0, FramebufferFormat.GR_GL_RGBA8)
            surface = Surface.makeFromBackendRenderTarget(context, target!!, SurfaceOrigin.BOTTOM_LEFT, SurfaceColorFormat.RGBA_8888, ColorSpace.sRGB, null)
            surfaceSize = full
        }
        val canvas = surface!!.canvas
        scene.measureAndLayout()
        if (inset == 0) {
            canvas.clear(background)
            scene.draw(canvas.asComposeCanvas())
        } else {
            canvas.clear(0)
            drawInFrame(canvas, size, inset.toFloat()) { scene.draw(canvas.asComposeCanvas()) }
        }
        surface!!.flushAndSubmit()
        if (!shown) {
            shown = true
            Trace.mark("window shown")
        }
        return true
    }

    /** Draws [content] with rounded corners, a shadow and a thin outline, [inset] pixels inside the surface. */
    private inline fun drawInFrame(canvas: Canvas, size: IntSize, inset: Float, content: () -> Unit) {
        val unit = scale.toFloat()
        val outline = RRect.makeXYWH(inset, inset, size.width.toFloat(), size.height.toFloat(), CORNER * unit, CORNER * unit, 0f, 0f)
        Paint().use { paint ->
            MaskFilter.makeBlur(FilterBlurMode.NORMAL, SHADOW_BLUR * unit).use { blur ->
                paint.color = SHADOW_COLOR
                paint.maskFilter = blur
                canvas.save()
                canvas.translate(0f, SHADOW_DROP * unit)
                canvas.drawRRect(outline, paint)
                canvas.restore()
            }
        }
        canvas.save()
        canvas.clipRRect(outline, true)
        canvas.clear(background)
        canvas.translate(inset, inset)
        content()
        canvas.restore()
        Paint().use { paint ->
            paint.color = OUTLINE_COLOR
            paint.mode = PaintMode.STROKE
            paint.strokeWidth = unit
            paint.isAntiAlias = true
            canvas.drawRRect(outline, paint)
        }
    }

    // ── Window state ───────────────────────────────────────────────────────

    internal fun onConfigure(event: Event.WindowConfigure) {
        info.isWindowFocused = event.active
        val client = event.decorationMode as? WindowDecorationMode.Client
        margin = client?.frame?.padding?.left?.rawLogical ?: 0
        controls = if (client == null || event.fullscreen) null else {
            WindowControls(event.maximized, event.capabilities.minimize, event.capabilities.maximize, actions)
        }
        dirty = true
    }

    private val actions = object : WindowActions {
        override fun startMove() {
            native.startMove(press?.serial ?: return)
            releaseLeft()
        }
        override fun toggleMaximized() = if (controls?.maximized == true) native.unmaximize() else native.maximize()
        override fun minimize() = native.minimize()
        override fun close() = this@KdtWindow.close()
        override fun showMenu() {
            val at = press ?: return
            native.showMenu(at.serial, at.locationInWindow)
        }
    }

    internal fun onScale(newScale: Double) {
        scale = newScale
        scene.density = Density(scale.toFloat())
        dirty = true
    }

    internal fun onKeyboardFocus(focused: Boolean) {
        info.isWindowFocused = focused
    }

    internal fun onModifiers(modifiers: PointerKeyboardModifiers) {
        info.keyboardModifiers = modifiers
    }

    /** Closes after the current event: it may be called from inside this window's own composition. */
    fun close() {
        if (closed) return
        closed = true
        KdtHost.post {
            scene.close() // disposes the composition, so the view model's onCleared runs (Main.kt rememberWindowViewModel)
            gl?.abandon() // the EGL context isn't current here: Skia must not touch GL while freeing
            surface?.close()
            target?.close()
            gl?.close()
            native.close()
            onClosed(this)
        }
    }

    // ── Pointer ────────────────────────────────────────────────────────────

    internal fun onPointer(type: PointerEventType, at: LogicalPoint, button: PointerButton? = null) {
        pointer = px(at)
        if (type == PointerEventType.Move) updateEdge()
        scene.sendPointerEvent(type, pointer, type = PointerType.Mouse, buttons = buttons, keyboardModifiers = info.keyboardModifiers, button = button)
    }

    /** The resize cursor while the pointer is on the window's margin, and Compose's own inside. */
    private fun updateEdge() {
        val now = if (margin == 0) null else {
            resizeEdge(pointer.x / scale, pointer.y / scale, scene.size!!.width / scale, scene.size!!.height / scale, RESIZE_CORNER)
        }
        if (now == edge) return
        edge = now
        native.setPointerShape(now?.pointerShape() ?: icon)
    }

    internal fun onPress(event: Event.MouseDown) {
        press = event
        val resizing = edge
        if (resizing == null) onButton(event.button, down = true, at = event.locationInWindow)
        else if (event.button == MouseButton.LEFT) native.startResize(event.serial, resizing)
    }

    internal fun onButton(button: MouseButton, down: Boolean, at: LogicalPoint) {
        setButton(button, down)
        onPointer(if (down) PointerEventType.Press else PointerEventType.Release, at, composeButton(button))
    }

    internal fun onScroll(event: Event.ScrollWheel) {
        // A mouse wheel reports steps (120 per notch); a touchpad reports distance in logical pixels.
        fun steps(d: ScrollData) = if (d.wheelValue120 != 0) d.wheelValue120 / 120f else (d.delta.rawLogical / PIXELS_PER_WHEEL_STEP).toFloat()
        pointer = px(event.locationInWindow)
        scene.sendPointerEvent(
            PointerEventType.Scroll, pointer, scrollDelta = Offset(steps(event.horizontalScroll), steps(event.verticalScroll)),
            type = PointerType.Mouse, buttons = buttons, keyboardModifiers = info.keyboardModifiers,
        )
    }

    private fun px(p: LogicalPoint) = Offset(((p.x.rawLogical - margin) * scale).toFloat(), ((p.y.rawLogical - margin) * scale).toFloat())

    private fun composeButton(b: MouseButton) = when (b) {
        MouseButton.LEFT -> PointerButton.Primary
        MouseButton.RIGHT -> PointerButton.Secondary
        MouseButton.MIDDLE -> PointerButton.Tertiary
        MouseButton.SIDE -> PointerButton.Back
        MouseButton.EXTRA -> PointerButton.Forward
        else -> null
    }

    private fun setButton(b: MouseButton, down: Boolean) {
        val p = buttons
        buttons = PointerButtons(
            isPrimaryPressed = if (b == MouseButton.LEFT) down else p.isPrimaryPressed,
            isSecondaryPressed = if (b == MouseButton.RIGHT) down else p.isSecondaryPressed,
            isTertiaryPressed = if (b == MouseButton.MIDDLE) down else p.isTertiaryPressed,
            isBackPressed = if (b == MouseButton.SIDE) down else p.isBackPressed,
            isForwardPressed = if (b == MouseButton.EXTRA) down else p.isForwardPressed,
        )
    }

    // ── Keyboard ───────────────────────────────────────────────────────────

    /** Sends one key to the scene (plus KEY_TYPED for the text it types). Returns whether the window used it. */
    internal fun onKey(keyCode: UInt, keySym: UInt, characters: String?, down: Boolean, held: Set<KeyModifiers>): Boolean {
        val key = KdtKeys.awtKey(keyCode, keySym)
        val mask = KdtKeys.awtModifiers(held)
        val now = System.currentTimeMillis()
        var used = false
        // AWT has no release for a key it doesn't know.
        if (down || key.code != AwtKeyEvent.VK_UNDEFINED) {
            val char = if (down) characters?.singleOrNull() ?: AwtKeyEvent.CHAR_UNDEFINED else AwtKeyEvent.CHAR_UNDEFINED
            val id = if (down) AwtKeyEvent.KEY_PRESSED else AwtKeyEvent.KEY_RELEASED
            used = scene.sendKeyEvent(AwtKeyEvent(keySource, id, now, mask, key.code, char, key.location).toCompose())
        }
        if (down && KdtKeys.typesText(held, characters)) {
            for (c in characters!!) {
                val typed = AwtKeyEvent(keySource, AwtKeyEvent.KEY_TYPED, now, mask, AwtKeyEvent.VK_UNDEFINED, c, AwtKeyEvent.KEY_LOCATION_UNKNOWN)
                used = scene.sendKeyEvent(typed.toCompose()) || used
            }
        }
        if (down && !used && key.code == AwtKeyEvent.VK_ESCAPE) used = back.dispatch()
        return used
    }

    // invokeWithArguments, not invoke: ProGuard rejects the signature-polymorphic invoke ("can't find referenced method").
    private fun AwtKeyEvent.toCompose() = KeyEvent(TO_COMPOSE.invokeWithArguments(this))

    // ── Drag and drop ──────────────────────────────────────────────────────

    /** Another app's drag is over the window: offer to copy files (never move), and highlight the target. */
    internal fun queryDrop(query: DragAndDropQueryData): DragAndDropQueryResponse {
        val files = KdtClipboard.URI_LIST in query.mimeTypes
        drag?.hoverExternal(if (files) px(query.locationInWindow) else null)
        val copy = SupportedActionsForMime(KdtClipboard.URI_LIST, setOf(DragAndDropAction.Copy), DragAndDropAction.Copy)
        return DragAndDropQueryResponse(if (files) listOf(copy) else emptyList())
    }

    internal fun onDrop(event: Event.DropPerformed) {
        val files = event.content?.takeIf { it.mimeType == KdtClipboard.URI_LIST }
            ?.let { FileUris.parse(it.data.decodeToString()) }.orEmpty()
        Trace.count("kdt drop in")
        drag?.dropExternal(px(event.locationInWindow), files)
    }

    internal fun onDropLeave() {
        drag?.hoverExternal(null)
    }

    /** Called when an in-window drag leaves the window (LocalFileDragOut): hands it to a Wayland drag, copy only. */
    fun startDragOut(paths: List<String>, @Suppress("UNUSED_PARAMETER") onFailure: (String) -> Unit) {
        KdtHost.dragOutData = FileUris.uriList(paths)
        Trace.count("kdt drag out started")
        native.startDragAndDrop(StartDragAndDropParams(listOf(KdtClipboard.URI_LIST), setOf(DragAndDropAction.Copy), null))
        releaseLeft()
    }

    /** The compositor owns the pointer now: ends Compose's gesture, or it would wait for a release that never comes. */
    private fun releaseLeft() {
        setButton(MouseButton.LEFT, false)
        KdtHost.post {
            if (!closed) {
                scene.sendPointerEvent(
                    PointerEventType.Release, pointer, type = PointerType.Mouse, buttons = buttons,
                    keyboardModifiers = info.keyboardModifiers, button = PointerButton.Primary,
                )
            }
        }
    }

    private companion object {
        // ── Control Panel ──────────────────────────────────────────────────
        /** Touchpad scroll distance (logical px) that counts as one wheel step. Tune in Phase 4 against the X11 window. */
        const val PIXELS_PER_WHEEL_STEP = 40.0

        /** Transparent margin around a window Wayfinder frames itself (logical px): room for its shadow and resize edges. */
        const val FRAME_MARGIN = 24

        /** How far outside the window its edges can be grabbed, and how far along an edge a corner reaches. */
        const val RESIZE_GRAB = 8
        const val RESIZE_CORNER = 16.0

        /** The window's frame: top corner radius, shadow and outline. */
        const val CORNER = 10f
        const val SHADOW_BLUR = 8f
        const val SHADOW_DROP = 3f
        const val SHADOW_COLOR = 0x66000000
        const val OUTLINE_COLOR = 0x33808080

        /** Until the theme sets [background]: the dark window colour. */
        const val DEFAULT_BACKGROUND = 0xFF101418.toInt()

        /** Compose's own AWT → Compose key conversion (KeyEvent_desktopKt.toComposeEvent) is internal: call it by handle. */
        val TO_COMPOSE: MethodHandle = MethodHandles.lookup().findStatic(
            Class.forName("androidx.compose.ui.input.key.KeyEvent_desktopKt"),
            "toComposeEvent",
            MethodType.methodType(Any::class.java, AwtKeyEvent::class.java),
        )
    }
}

/** The Wayland cursor for a Compose pointer icon. Compose desktop's icons wrap an AWT cursor (AwtCursor.getCursor). */
internal fun pointerShape(icon: PointerIcon): PointerShape {
    val type = runCatching { (icon.javaClass.getMethod("getCursor").invoke(icon) as Cursor).type }.getOrDefault(Cursor.DEFAULT_CURSOR)
    return when (type) {
        Cursor.HAND_CURSOR -> PointerShape.Pointer
        Cursor.TEXT_CURSOR -> PointerShape.Text
        Cursor.CROSSHAIR_CURSOR -> PointerShape.Crosshair
        Cursor.WAIT_CURSOR -> PointerShape.Wait
        Cursor.MOVE_CURSOR -> PointerShape.Move
        Cursor.E_RESIZE_CURSOR, Cursor.W_RESIZE_CURSOR -> PointerShape.EwResize
        Cursor.N_RESIZE_CURSOR, Cursor.S_RESIZE_CURSOR -> PointerShape.NsResize
        Cursor.NE_RESIZE_CURSOR, Cursor.SW_RESIZE_CURSOR -> PointerShape.NeswResize
        Cursor.NW_RESIZE_CURSOR, Cursor.SE_RESIZE_CURSOR -> PointerShape.NwseResize
        else -> PointerShape.Default
    }
}
