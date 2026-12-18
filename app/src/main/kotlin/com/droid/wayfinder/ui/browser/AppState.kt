// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.browser

import com.droid.wayfinder.data.fs.Checksums
import com.droid.wayfinder.data.remote.ConnectConfig
import com.droid.wayfinder.data.fs.DirectoryIndex
import com.droid.wayfinder.data.remote.SavedServer
import com.droid.wayfinder.data.fs.Conflict
import com.droid.wayfinder.data.cloud.DropboxAccount
import com.droid.wayfinder.data.cloud.DropboxCodeSession
import com.droid.wayfinder.data.browse.FileEntry
import com.droid.wayfinder.data.fs.FsSpace
import com.droid.wayfinder.data.media.ImageInfo
import com.droid.wayfinder.data.browse.Marks
import com.droid.wayfinder.data.media.MediaInfo
import com.droid.wayfinder.data.cloud.OneDriveAccount
import com.droid.wayfinder.data.cloud.OneDriveDeviceCodeSession
import com.droid.wayfinder.data.fs.PosixInfo
import com.droid.wayfinder.data.fs.Progress
import com.droid.wayfinder.data.browse.ThemeMode
import com.droid.wayfinder.ui.benchmark.BenchmarkProgress
import com.droid.wayfinder.ui.list.visibleColumnsForWidthDp

data class RootVolume(val path: String, val label: String, val removable: Boolean, val subtitle: String? = null)

/** A mounted location in the sidebar's "Network & cloud" section: a saved server ([key] = credential key). */
data class Mount(val path: String, val label: String, val subtitle: String?, val key: String)

data class Clipboard(val paths: List<String>, val cut: Boolean)

data class TreeState(
    val expanded: Set<String> = emptySet(),
    val children: Map<String, List<FileEntry>> = emptyMap(),
    val loading: Set<String> = emptySet(),
)

data class OpStatus(
    val id: Long,
    val progress: Progress,
    val error: String? = null,
    val finished: Boolean = false,
)

sealed interface Dialog {
    data class Rename(val path: String, val name: String) : Dialog
    data class NewItem(val kind: com.droid.wayfinder.data.browse.NewItemKind) : Dialog {
        constructor(folder: Boolean) : this(if (folder) com.droid.wayfinder.data.browse.NewItemKind.Folder else com.droid.wayfinder.data.browse.NewItemKind.TextFile)
    }
    data class Delete(val paths: List<String>) : Dialog
    /**
     * [posix]/[space] are filled for local items; [checksums] (SHA-256 + CRC32) for a single regular file,
     * with [hashProgress] shown while they are being computed; [mediaInfo] for a single audio/video file;
     * [imageInfo] for a single raster/RAW image file.
     */
    data class Properties(
        val entries: List<FileEntry>, val bytes: Long? = null, val items: Int? = null,
        val posix: PosixInfo? = null, val space: FsSpace? = null,
        val checksums: Checksums? = null, val hashProgress: String? = null,
        val mediaInfo: MediaInfo? = null, val mediaLoading: Boolean = false, val mediaError: String? = null,
        val imageInfo: ImageInfo? = null, val imageLoading: Boolean = false, val imageError: String? = null,
    ) : Dialog
    data class ConflictPrompt(val sources: List<String>, val dest: String, val move: Boolean, val names: List<String>) : Dialog
    data class Compress(val sources: List<String>, val suggested: String) : Dialog
    /** Password prompt shown only when extracting, opening, or copying out of a password-protected ZIP. */
    data class ZipPassword(
        val archivePath: String,
        val archiveName: String,
        val error: String? = null,
        val verifying: Boolean = false,
        val targetInnerPath: String? = null,
    ) : Dialog
    /** "Connect to Server" (Ctrl+Shift+K); [initial] pre-fills the form (e.g. when reconnecting a saved server). */
    data class Connect(val initial: ConnectConfig? = null) : Dialog
    /** "Connect Microsoft OneDrive"; [reauthAccountId] pre-selects an existing account when re-signing in. */
    data class ConnectOneDrive(val reauthAccountId: String? = null) : Dialog
    /** "Connect Dropbox"; [reauthAccountId] pre-selects an existing account when re-signing in. */
    data class ConnectDropbox(val reauthAccountId: String? = null) : Dialog
    data class SmbAuth(val host: String, val user: String = "", val domain: String = "") : Dialog
    data object Shortcuts : Dialog
    data class OpenWith(
        val path: String,
        val apps: List<com.droid.wayfinder.platform.AppChoice>,
        val type: String = "",
        val typeDescription: String = "",
        val allApps: List<com.droid.wayfinder.platform.AppChoice> = emptyList(),
    ) : Dialog
    /** [existing] = every name in [dir], used for conflict detection. */
    data class BatchRename(val dir: String, val items: List<FileEntry>, val existing: List<String>) : Dialog
    /** App version, Apache-2.0 license summary, and bundled open-source third-party notices. */
    data object About : Dialog
    /** The finished Settings benchmark, with buttons to save it. */
    data class BenchmarkResult(val report: com.droid.wayfinder.data.benchmark.BenchmarkReport) : Dialog
    /** Unified Settings modal/sheet (`Ctrl+,`), opening at [initialSection]. */
    data class Settings(
        val initialSection: com.droid.wayfinder.data.browse.SettingsSection = com.droid.wayfinder.data.browse.SettingsSection.Integrations,
    ) : Dialog
}

sealed interface UiEvent {
    /** [chooser] = always show the "Open with" app chooser. */
    data class OpenFile(val path: String, val chooser: Boolean = false) : UiEvent
    data class Toast(
        val message: String,
        val undo: Boolean = false,
        val key: String? = null,
        val durationMs: Long? = null,
    ) : UiEvent
    /** [what] names the copied value in the confirmation ("Path copied", "SHA-256 copied"). */
    data class CopyText(val text: String, val what: String = "Path") : UiEvent
    /** Open an independent window, optionally at [path]. */
    data class NewWindow(val path: String?) : UiEvent
    /** Open an HTTPS URL in the system browser (e.g. Microsoft OAuth sign-in or OneDrive Web). */
    data class OpenExternalUrl(val url: String) : UiEvent
    /** The last tab was closed: close this window. */
    data object Finish : UiEvent
}

data class AppState(
    val tabs: List<TabState> = emptyList(),
    val activeId: Long = -1,
    val roots: List<RootVolume> = emptyList(),
    val pins: List<String> = emptyList(),
    val network: List<FileEntry> = emptyList(),
    val scanning: Boolean = false,
    val clipboard: Clipboard? = null,
    val showHidden: Boolean = false,
    val sidebarVisible: Boolean = true,
    val previewVisible: Boolean = false,
    val sidebarWidth: Float = 248f,
    val gridSize: Float = 128f,
    val tree: TreeState = TreeState(),
    val ops: List<OpStatus> = emptyList(),
    val dialog: Dialog? = null,
    /** Set while the Settings benchmark runs. */
    val benchmark: BenchmarkProgress? = null,
    val addressEditing: Boolean = false,
    val textFocus: Boolean = false,
    val canUndo: Boolean = false,
    val closedTabs: List<String> = emptyList(),
    val gridColumns: Int = 1,
    val pageSize: Int = 10,
    val focusSearch: Int = 0,
    /** Path shown in the Quick Look overlay (Space), or null when closed. */
    val quickLook: String? = null,
    val canRedo: Boolean = false,
    /** Dual-pane commander: [secondary] is the right pane (not shown in the tab strip). */
    val dualPane: Boolean = false,
    val secondary: TabState? = null,
    val rightActive: Boolean = false,
    val paletteOpen: Boolean = false,
    /** Most recently visited folders, newest first. */
    val recentFolders: List<String> = emptyList(),
    /** Stars and color tags (shared by all windows). */
    val marks: Marks = Marks(),
    /** Interface zoom factor (0.7–1.6). */
    val zoom: Float = 1f,
    val theme: ThemeMode = ThemeMode.System,
    /** Drives with a file system that are not mounted; a click mounts one (see BrowserViewModel.mountDrive). */
    val unmountedDrives: List<com.droid.wayfinder.data.fs.BlockDevice> = emptyList(),
    /** Device being mounted right now (its sidebar row shows a spinner), or null. */
    val mountingDrive: String? = null,
    /** Optional Details-view columns. */
    val modifiedColumn: Boolean = true,
    val typeColumn: Boolean = true,
    val sizeColumn: Boolean = true,
    val tagsColumn: Boolean = false,
    val permsColumn: Boolean = false,
    val columnOrder: List<com.droid.wayfinder.data.browse.SortKey> = com.droid.wayfinder.data.browse.DEFAULT_METADATA_COLUMNS,
    val columnWidths: Map<com.droid.wayfinder.data.browse.SortKey, Float> = com.droid.wayfinder.data.browse.DEFAULT_COLUMN_WIDTHS,
    /** Whether Wayfinder's bottom item-count bar is visible inside the file pane. */
    val statusBarVisible: Boolean = true,
    /** Transient modal navigation drawer open state on compact (< 600.dp) viewports. */
    val compactSidebarOpen: Boolean = false,
    /** Incremented to ask the sidebar to scroll to the active folder (Alt+Shift+L). */
    val treeLocate: Int = 0,
    /** True in windows opened with Ctrl+N (they don't persist the tab session). */
    val secondaryWindow: Boolean = false,
    /** Saved servers shown in the sidebar. */
    val mounts: List<Mount> = emptyList(),
    /** Every remembered server (also ejected ones), offered in the Connect dialog. */
    val savedServers: List<SavedServer> = emptyList(),
    /** Connected Microsoft OneDrive Personal / Microsoft 365 accounts. */
    val oneDriveAccounts: List<OneDriveAccount> = emptyList(),
    /** Saved default Entra Application (Client) ID for Microsoft OneDrive OAuth 2.0. */
    val oneDriveDefaultClientId: String = "",
    /** True while an interactive OneDrive Browser PKCE or Device Code sign-in flow is awaiting completion. */
    val oneDriveSigningIn: Boolean = false,
    /** Non-null inline error message for the active ConnectOneDrive dialog. */
    val oneDriveAuthError: String? = null,
    /** Active OAuth 2.0 Device Code session being polled in the ConnectOneDrive dialog, if any. */
    val oneDriveDeviceSession: OneDriveDeviceCodeSession? = null,
    /** Connected Dropbox Personal / Business accounts. */
    val dropboxAccounts: List<DropboxAccount> = emptyList(),
    /** Saved default Dropbox App Key for OAuth 2.0 + PKCE. */
    val dropboxDefaultAppKey: String = "",
    /** True while an interactive Dropbox Browser PKCE or Code Paste sign-in flow is awaiting completion. */
    val dropboxSigningIn: Boolean = false,
    /** Non-null inline error message for the active ConnectDropbox dialog. */
    val dropboxAuthError: String? = null,
    /** Active no-redirect PKCE code-paste session in the ConnectDropbox dialog, if any. */
    val dropboxCodeSession: DropboxCodeSession? = null,
    /** Width in dp of the active Details-view pane when mounted, used to scope column-move actions to displayed columns. */
    val activeDetailsWidthDp: Float? = null,
    /** Effective font scale of the active Details-view pane. */
    val activeFontScale: Float = 1f,
    /** Visibility flags for optional sidebar integrations and sections. */
    val sidebarVisibility: com.droid.wayfinder.data.browse.SidebarVisibility = com.droid.wayfinder.data.browse.SidebarVisibility(),
    /** Bounded directory index backing omnibox-style autocomplete in the toolbar address bar. */
    val directoryIndex: DirectoryIndex = DirectoryIndex.EMPTY,
    /** True while a background directory index scan is actively running. */
    val directoryIndexing: Boolean = false,
    /** True while the address bar has an active suggestion that `Tab` should complete rather than moving focus. */
    val addressTabCompletable: Boolean = false,
) {
    /** The tab selected in the tab strip (left pane in dual-pane mode). */
    val mainTab: TabState get() = tabs.firstOrNull { it.id == activeId } ?: tabs.first()
    /** The pane that keyboard shortcuts and menus act on. */
    val active: TabState get() = if (dualPane && rightActive && secondary != null) secondary else mainTab
    /** The non-focused pane in dual-pane mode. */
    val otherPane: TabState? get() = if (!dualPane || secondary == null) null else if (rightActive) mainTab else secondary
    fun tabById(id: Long): TabState? = tabs.firstOrNull { it.id == id } ?: secondary?.takeIf { it.id == id }
    val rootLabels: Map<String, String>
        get() = roots.associate { com.droid.wayfinder.data.fs.FsPath.normalize(it.path) to it.label } +
            mounts.associate { com.droid.wayfinder.data.fs.FsPath.normalize(it.path) to it.label } +
            oneDriveAccounts.associate { com.droid.wayfinder.data.fs.FsPath.normalize(it.rootPath) to it.sidebarTitle } +
            dropboxAccounts.associate { com.droid.wayfinder.data.fs.FsPath.normalize(it.rootPath) to it.sidebarTitle }

    fun titleOf(path: String): String = when {
        com.droid.wayfinder.data.fs.FsPath.isVirtual(path) -> rootLabels[path] ?: com.droid.wayfinder.data.fs.FsPath.name(path)
        else -> rootLabels[com.droid.wayfinder.data.fs.FsPath.normalize(path)] ?: com.droid.wayfinder.data.fs.FsPath.name(path)
    }

    /** Normalized path of the user's home folder (the desktop "primary storage"). */
    val primaryRootPath: String?
        get() = com.droid.wayfinder.data.fs.FsPath.normalize(com.droid.wayfinder.platform.AppDirs.home.path)

    /** Human-readable path for headers, details, and the editable address bar (e.g. `Pixel 8a/Documents`). */
    fun displayPath(path: String, separator: String = "/"): String =
        com.droid.wayfinder.data.fs.FsPath.friendlyPath(path, rootLabels, separator)

    /** Compact path for the toolbar address bar: omits the redundant Home prefix. */
    fun addressBarPath(path: String): String {
        val norm = com.droid.wayfinder.data.fs.FsPath.normalize(path)
        val primary = primaryRootPath
        if (primary != null) {
            if (norm == primary) return ""
            if (com.droid.wayfinder.data.fs.FsPath.isWithin(primary, norm)) {
                return norm.removePrefix(primary).trimStart('/')
            }
        }
        return displayPath(norm, "/")
    }

    fun isColumnVisible(key: com.droid.wayfinder.data.browse.SortKey): Boolean = when (key) {
        com.droid.wayfinder.data.browse.SortKey.Name -> true
        com.droid.wayfinder.data.browse.SortKey.Modified -> modifiedColumn
        com.droid.wayfinder.data.browse.SortKey.Type -> typeColumn
        com.droid.wayfinder.data.browse.SortKey.Size -> sizeColumn
        com.droid.wayfinder.data.browse.SortKey.Tags -> tagsColumn
        com.droid.wayfinder.data.browse.SortKey.Permissions -> permsColumn
    }

    fun isSortKeyAvailable(
        key: com.droid.wayfinder.data.browse.SortKey,
        viewMode: com.droid.wayfinder.data.browse.ViewMode = active.viewMode,
    ): Boolean = viewMode != com.droid.wayfinder.data.browse.ViewMode.Details || isColumnVisible(key)

    fun columnWidth(key: com.droid.wayfinder.data.browse.SortKey): Float =
        (columnWidths[key] ?: com.droid.wayfinder.data.browse.defaultColumnWidth(key))
            .coerceIn(com.droid.wayfinder.data.browse.MIN_COLUMN_WIDTH_DP, com.droid.wayfinder.data.browse.MAX_COLUMN_WIDTH_DP)

    val visibleMetadataColumns: List<com.droid.wayfinder.data.browse.SortKey>
        get() = com.droid.wayfinder.data.settings.normalizeColumnOrder(columnOrder).filter { isColumnVisible(it) }

    val displayedMetadataColumns: List<com.droid.wayfinder.data.browse.SortKey>
        get() = activeDetailsWidthDp?.let { w -> visibleColumnsForWidthDp(this, w, activeFontScale) }
            ?: visibleMetadataColumns
}

val Conflict.label: String
    get() = when (this) {
        Conflict.Replace -> "Replace"
        Conflict.KeepBoth -> "Keep both"
        Conflict.Skip -> "Skip"
    }
