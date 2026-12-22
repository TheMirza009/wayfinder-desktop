// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.browse

import java.util.Locale
import com.droid.wayfinder.data.settings.Settings

enum class ViewMode { Details, List, Grid, Columns }

enum class SortKey { Name, Modified, Type, Size, Tags, Permissions }

const val MIN_NAME_COLUMN_WIDTH_DP = 140f
const val MIN_COLUMN_WIDTH_DP = 64f
const val MAX_COLUMN_WIDTH_DP = 360f

val DEFAULT_METADATA_COLUMNS: List<SortKey> = listOf(
    SortKey.Modified,
    SortKey.Type,
    SortKey.Size,
    SortKey.Tags,
    SortKey.Permissions,
)

val DEFAULT_COLUMN_WIDTHS: Map<SortKey, Float> = mapOf(
    SortKey.Modified to 168f,
    SortKey.Type to 132f,
    SortKey.Size to 88f,
    SortKey.Tags to 84f,
    SortKey.Permissions to 100f,
)

fun defaultColumnWidth(key: SortKey): Float = DEFAULT_COLUMN_WIDTHS[key] ?: 100f

fun defaultColumnVisible(key: SortKey): Boolean = when (key) {
    SortKey.Name, SortKey.Modified, SortKey.Type, SortKey.Size -> true
    SortKey.Tags, SortKey.Permissions -> false
}

val SortKey.headerLabel: String
    get() = when (this) {
        SortKey.Name -> "Name"
        SortKey.Modified -> "Date modified"
        SortKey.Type -> "Type"
        SortKey.Size -> "Size"
        SortKey.Tags -> "Tags"
        SortKey.Permissions -> "Permissions"
    }

enum class ThemeMode(val label: String) { System("System"), Light("Light"), Dark("Dark") }

/** How springy motion is (Settings → Appearance → Motion style). */
enum class MotionStyle(val label: String) { Expressive("Expressive"), Standard("Standard (Material You)") }

/** Animations that can be turned off one by one (Settings → Appearance → Animations). */
enum class AnimationKind(val label: String, val description: String) {
    StartupFade("Window fade-in", "Fade the window in when Wayfinder starts"),
    Hover("Hover highlights", "Fade highlights in and out under the pointer, quickly"),
    Ripple("Click ripples", "Show a ripple when you click buttons and sidebar items"),
    FolderFade("Folder transitions", "Fade in a folder's items when you open it"),
    TreeExpand("Folder tree", "Grow a folder's subfolders into the sidebar tree when you expand it, and fold them away"),
    Menus("Menus", "Grow right-click menus from the pointer and fold them away"),
    Tabs("Tabs", "Widen new tabs into place and shrink closed tabs away"),
    SmoothScroll("Smooth scrolling", "Glide when you scroll with the mouse wheel"),
}

/** Look-and-feel preferences shared by every window (SharedUi.uiPrefs). */
data class UiPrefs(
    /** Colors from Matugen (the wallpaper) instead of Wayfinder's own palette. */
    val matugenColors: Boolean = false,
    val motionStyle: MotionStyle = MotionStyle.Expressive,
    /** The master switch: false turns every animation off. */
    val animations: Boolean = true,
    /** Animations turned off one by one; they count only while [animations] is on. */
    val animationsOff: Set<AnimationKind> = emptySet(),
    /** Rows one mouse-wheel notch scrolls. */
    val wheelRows: Int = DEFAULT_WHEEL_ROWS,
    /** Offer "Open Terminal here" in right-click menus. */
    val openTerminalHere: Boolean = true,
    /** "Create New" is one submenu in the folder context menu (like Dolphin) instead of two flat rows. */
    val createNewAsSubmenu: Boolean = false,
    /** Lower memory mode (Settings → Performance): CPU drawing, fewer thumbnails in memory. Applies from the next start. */
    val lowMemory: Boolean = false,
    /** Settings → Window: a native Wayland window (docs/kdt-wayland-plan.md), used on Wayland sessions. Applies on restart. */
    val nativeWayland: Boolean = true,
    /** Typing the same letter again steps to the next file starting with it (Windows Explorer, Dolphin). */
    val typeAheadCycle: Boolean = true,
) {
    /** True when the master switch and [kind]'s own switch are both on. */
    fun animates(kind: AnimationKind): Boolean = animations && kind !in animationsOff

    fun withAnimation(kind: AnimationKind, on: Boolean): UiPrefs =
        copy(animationsOff = if (on) animationsOff - kind else animationsOff + kind)

    companion object {
        /** KDE's default wheel step (3 lines), which Dolphin uses. */
        const val DEFAULT_WHEEL_ROWS = 3
        val WHEEL_ROWS = 1..10

        fun parseAnimationsOff(raw: String?): Set<AnimationKind> =
            raw.orEmpty().split(',').mapNotNull { token -> AnimationKind.entries.firstOrNull { it.name == token.trim() } }.toSet()
    }
}

enum class SidebarModule {
    OneDrive,
    Dropbox,
    NetworkAndCloud,
    ColorTags,
}

data class SidebarVisibility(
    val hidden: Set<SidebarModule> = emptySet(),
) {
    fun isVisible(module: SidebarModule): Boolean = module !in hidden

    val oneDrive: Boolean get() = isVisible(SidebarModule.OneDrive)
    val dropbox: Boolean get() = isVisible(SidebarModule.Dropbox)
    val networkAndCloud: Boolean get() = isVisible(SidebarModule.NetworkAndCloud)
    val colorTags: Boolean get() = isVisible(SidebarModule.ColorTags)

    fun withVisible(module: SidebarModule, visible: Boolean): SidebarVisibility =
        copy(hidden = if (visible) hidden - module else hidden + module)

    fun serialize(): String = hidden.joinToString(",") { it.name }

    companion object {
        fun parse(raw: String?): SidebarVisibility {
            if (raw.isNullOrBlank()) return SidebarVisibility()
            val parsed = raw.split(',', '\n').mapNotNull { token ->
                val t = token.trim()
                SidebarModule.entries.firstOrNull { it.name.equals(t, ignoreCase = true) }
            }.toSet()
            return SidebarVisibility(parsed)
        }
    }
}

enum class SettingsSection {
    Integrations,
    Appearance,
    FilesAndView,
    Performance,
    SystemAndAbout,
}

/** Finder-style color labels; [argb] is the dot color. */
enum class ColorTag(val label: String, val argb: Long) {
    Urgent("Urgent", 0xFFD93025), Review("Review", 0xFFE8710A), WIP("WIP", 0xFFF9AB00),
    Approved("Approved", 0xFF1E8E3E), Spec("Spec", 0xFF1A73E8), Build("Build", 0xFF9334E6),
    Archive("Archive", 0xFF80868B);

    companion object {
        fun fromName(n: String): ColorTag? = entries.firstOrNull { it.name.equals(n, ignoreCase = true) }
    }
}

enum class FileKind(val label: String) {
    Folder("Folder"), Image("Image"), Video("Video"), Audio("Audio"), Pdf("PDF document"),
    Document("Document"), Sheet("Spreadsheet"), Slides("Presentation"), Archive("Archive"),
    Code("Source code"), Apk("Android app"), Text("Text file"), Other("File");

    companion object {
        private val map: Map<String, FileKind> = buildMap {
            fun add(kind: FileKind, vararg exts: String) = exts.forEach { put(it, kind) }
            add(Image, "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "svg")
            add(Video, "mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v", "ts")
            add(Audio, "mp3", "wav", "flac", "ogg", "m4a", "aac", "opus", "amr")
            add(Pdf, "pdf")
            add(Document, "doc", "docx", "odt", "rtf", "pages")
            add(Sheet, "xls", "xlsx", "ods", "csv", "numbers")
            add(Slides, "ppt", "pptx", "odp", "key")
            add(Archive, "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz")
            add(
                Code,
                "kt", "java", "py", "js", "jsx", "tsx", "mjs", "cjs", "mts", "cts",
                "html", "css", "scss", "sass", "less", "json", "xml", "c", "cpp", "cc", "cxx", "h", "hpp",
                "rs", "go", "dart", "swift", "rb", "php", "cs", "sql", "sh", "bat", "ps1",
                "gradle", "kts", "toml", "properties", "pro", "cmake", "mk", "lock",
                "proto", "graphql", "vue", "svelte", "yml", "yaml", "md",
            )
            add(Apk, "apk", "aab", "xapk")
            add(Text, "txt", "log", "ini", "conf")
        }

        fun fromName(name: String): FileKind {
            val dot = name.lastIndexOf('.')
            if (dot <= 0 || dot >= name.lastIndex) return Other
            val ext = name.substring(dot + 1).lowercase(Locale.ROOT)
            return map[ext] ?: Other
        }
    }
}

/** True when [name] has a non-empty file extension after a non-leading dot (e.g. `a.txt`, `.hidden.png`). */
fun hasFileExtension(name: String): Boolean {
    val dot = name.lastIndexOf('.')
    return dot > 0 && dot < name.lastIndex
}

/** A single item in a folder listing (local file, SMB entry, SMB share/server, ...). */
data class FileEntry(
    val path: String,
    val name: String,
    val isDir: Boolean,
    val size: Long = 0L,
    val modified: Long = 0L,
    val isHidden: Boolean = name.startsWith("."),
    val isServer: Boolean = false,
    val isShare: Boolean = false,
    val subtitle: String? = null,
    /** POSIX st_mode for local files (0 = unknown). */
    val mode: Int = 0,
    /** True for symbolic links (local files): recursive operations never descend into linked folders. */
    val isLink: Boolean = false,
    /** True for password-protected entries inside an archive. */
    val isEncrypted: Boolean = false,
) {
    // Computed once per entry: the sort and every row read them again and again. They aren't part of equals or copy.
    val extension: String = run {
        if (isDir) return@run ""
        val dot = name.lastIndexOf('.')
        if (dot > 0 && dot < name.lastIndex) name.substring(dot + 1) else ""
    }
    val kind: FileKind = if (isDir) FileKind.Folder else FileKind.fromName(name)
    val typeLabel: String = when {
        isServer -> "Server"
        isShare -> "Network share"
        isDir -> "Folder"
        extension.isNotEmpty() && kind == FileKind.Other -> "${extension.uppercase()} file"
        else -> kind.label
    }
}
