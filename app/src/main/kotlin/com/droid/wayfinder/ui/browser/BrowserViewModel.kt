// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.browser

import com.droid.wayfinder.data.browse.NewItemKind
import com.droid.wayfinder.data.browse.NewTemplate
import com.droid.wayfinder.data.browse.NewTemplates
import com.droid.wayfinder.data.fs.FolderWatcher
import com.droid.wayfinder.ui.benchmark.STEPS
import com.droid.wayfinder.data.recent.RecentlyUsedXbel
import com.droid.wayfinder.data.media.MediaThumbnails
import com.droid.wayfinder.platform.AppChoice
import com.droid.wayfinder.platform.AppsForType
import com.droid.wayfinder.platform.DesktopOpen
import com.droid.wayfinder.platform.FileClipboard
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.droid.wayfinder.data.browse.ColorTag
import com.droid.wayfinder.data.fs.Conflict
import com.droid.wayfinder.data.fs.DirectoryIndex
import com.droid.wayfinder.data.fs.DirectorySource
import com.droid.wayfinder.data.browse.FileEntry
import com.droid.wayfinder.data.browse.FileKind
import com.droid.wayfinder.data.fs.FileInfo
import com.droid.wayfinder.data.fs.FileOperations
import com.droid.wayfinder.data.fs.FileRepository
import com.droid.wayfinder.data.fs.IndexedDirectory
import com.droid.wayfinder.data.fs.FsPath
import com.droid.wayfinder.data.fs.GvfsNames
import com.droid.wayfinder.data.fs.LocalFileSystem
import com.droid.wayfinder.data.fs.StartupListing
import com.droid.wayfinder.data.cloud.DropboxAccount
import com.droid.wayfinder.data.cloud.DropboxAccountStore
import com.droid.wayfinder.data.cloud.DropboxAuthManager
import com.droid.wayfinder.data.cloud.DropboxRestFileSystem
import com.droid.wayfinder.data.cloud.OneDriveAccount
import com.droid.wayfinder.data.cloud.OneDriveAccountStore
import com.droid.wayfinder.data.cloud.OneDriveAuthManager
import com.droid.wayfinder.data.cloud.OneDriveRestFileSystem
import com.droid.wayfinder.data.fs.Progress
import com.droid.wayfinder.data.recent.RecentFiles
import com.droid.wayfinder.data.browse.RecentsFilter
import com.droid.wayfinder.data.browse.RenamePlan
import com.droid.wayfinder.data.browse.SearchFilter
import com.droid.wayfinder.data.browse.SearchScope
import com.droid.wayfinder.data.remote.ServerStore
import com.droid.wayfinder.data.settings.Settings
import com.droid.wayfinder.data.remote.ConnectConfig
import com.droid.wayfinder.data.remote.CredentialProvider
import com.droid.wayfinder.data.remote.FtpFileSystem
import com.droid.wayfinder.data.remote.Protocol
import com.droid.wayfinder.data.archive.ZipCompressOptions
import com.droid.wayfinder.data.archive.ZipCrypto
import com.droid.wayfinder.data.archive.ZipPasswordRequiredException
import com.droid.wayfinder.data.remote.RemoteAuthException
import com.droid.wayfinder.data.fs.RemoteFileSystem
import com.droid.wayfinder.data.remote.RemoteUri
import com.droid.wayfinder.data.remote.SavedServer
import com.droid.wayfinder.data.remote.SmbCred
import com.droid.wayfinder.data.remote.SmbFileSystem
import com.droid.wayfinder.data.remote.WebDavFileSystem
import com.droid.wayfinder.data.browse.SettingsSection
import com.droid.wayfinder.data.browse.SidebarModule
import com.droid.wayfinder.data.browse.SidebarVisibility
import com.droid.wayfinder.data.browse.SortKey
import com.droid.wayfinder.data.browse.typeAheadMatch
import com.droid.wayfinder.data.browse.ThemeMode
import com.droid.wayfinder.data.fs.Transfer
import com.droid.wayfinder.data.fs.Trashed
import com.droid.wayfinder.data.fs.TrashManager
import com.droid.wayfinder.data.browse.ViewMode
import com.droid.wayfinder.data.browse.foldForSearch
import com.droid.wayfinder.data.browse.naturalCompare
import com.droid.wayfinder.platform.AppDirs
import com.droid.wayfinder.platform.getString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import com.droid.wayfinder.platform.Trace
import com.droid.wayfinder.platform.MimeDefaults
import kotlin.math.roundToInt
import com.droid.wayfinder.ui.SharedDiscovery
import com.droid.wayfinder.ui.SharedUi
import com.droid.wayfinder.ui.benchmark.BenchmarkProgress
import com.droid.wayfinder.ui.chrome.Sidebar
import com.droid.wayfinder.ui.icuString
import com.droid.wayfinder.ui.preview.hasQuickLookPreview
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import com.droid.wayfinder.ui.list.visibleColumnsForWidthDp

/**
 * Undo/redo records. Performing a record's inverse yields the record that reverses it again, so the same
 * types serve both stacks: Renames ↔ Renames, Moves ↔ Moves, Created ↔ TrashOp.
 */
private sealed interface Undo {
    /** Items renamed from `first` to `second` (full paths). */
    data class Renames(val pairs: List<Pair<String, String>>) : Undo
    data class Moves(val items: List<Transfer>) : Undo
    data class TrashOp(val items: List<Trashed>) : Undo
    data class Created(val paths: List<String>) : Undo
    data class SidebarModuleToggle(val module: SidebarModule, val previousVisible: Boolean) : Undo
    /** The default for [type] is [otherId]; undoing makes it [restoreId] again. */
    data class DefaultApp(val type: String, val restoreId: String, val otherId: String) : Undo
}

/** Launch options for one window. */
data class LaunchOptions(
    /** Folder or file to open; null = restore saved tabs (primary window) or Home. */
    val startPath: String? = null,
    /** True for windows opened with Ctrl+N: they do not save their tabs. */
    val secondaryWindow: Boolean = false,
    /** The window calls [BrowserViewModel.startBackgroundWork] itself, after its first frame. */
    val deferBackgroundWork: Boolean = false,
)

/** State holder for one window. */
class BrowserViewModel(private val launch: LaunchOptions = LaunchOptions()) : ViewModel() {
    companion object {
        private const val RECENT_DAYS = 30
        private const val FOLDER_DEBOUNCE_MS = 150L
        private const val DRIVE_DEBOUNCE_MS = 500L
        private const val MOUNT_TOAST_MS = 9000L
        internal const val RECENTS_CACHE_TTL_MS = 60_000L
        internal const val THUMBS_DIR = "thumbs"
        internal const val REMOTE_THUMB_MAX_IMAGE_BYTES = 40L * 1024 * 1024
        internal const val REMOTE_THUMB_VIDEO_PREFIX_BYTES = 16L * 1024 * 1024
        internal const val EPHEMERAL_TOAST_DURATION_MS = 1_500L
        private val indexDispatcher = Dispatchers.IO.limitedParallelism(1)
        private val ADDRESS_SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://")
    }

    private val settings = Settings()
    private val secondaryWindow: Boolean = launch.secondaryWindow
    private val startPath: String? = launch.startPath?.takeIf { it.isNotBlank() && !it.contains('\u0000') }
    private val servers = ServerStore()
    private val smb = SmbFileSystem(servers)
    private val dav = WebDavFileSystem(servers)
    private val ftp = FtpFileSystem(servers)
    internal val oneDriveStore = OneDriveAccountStore()
    internal val oneDriveAuth = OneDriveAuthManager(oneDriveStore)
    internal val onedrive = OneDriveRestFileSystem(AppDirs.cache, oneDriveAuth)
    internal val dropboxStore = DropboxAccountStore()
    internal val dropboxAuth = DropboxAuthManager(dropboxStore)
    internal val dropbox = DropboxRestFileSystem(AppDirs.cache, dropboxStore, dropboxAuth)
    private val primary: String = AppDirs.home.path
    private val trash = TrashManager()
    private val discovery = SharedDiscovery.acquire()
    internal val scanProgress: StateFlow<Float> = discovery.progress
    private var backgroundWorkStarted = false
    private val repo = FileRepository(
        LocalFileSystem(), smb, trash, networkRoot = { networkEntries() },
        byScheme = mapOf(
            "dav" to dav, "davs" to dav, "ftp" to ftp, "ftps" to ftp,
            RemoteUri.ONEDRIVE_SCHEME to onedrive,
            RemoteUri.DROPBOX_SCHEME to dropbox,
        ),
    )
    private val folderWatcher = FolderWatcher(viewModelScope, FOLDER_DEBOUNCE_MS, ::onFolderChanged)
    private val driveWatcher = FolderWatcher(viewModelScope, DRIVE_DEBOUNCE_MS) {
        watchDriveFolders()
        refreshMounts()
        refreshDrives()
    }
    /** Drives lsblk reported last (see refreshDrives); loadRoots reads only this, never lsblk itself. */
    @Volatile private var blockDevices: List<com.droid.wayfinder.data.fs.BlockDevice> = emptyList()
    /** Reads the drives one at a time: a network mount that hangs holds up later reads, never the window. */
    private val rootsDispatcher = Dispatchers.IO.limitedParallelism(1)
    internal val vmSessionId: String = java.util.UUID.randomUUID().toString()
    private val fileOps = FileOperations(repo, stagingRoot = File(AppDirs.cache, "zip-stage/$vmSessionId"))

    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()

    // The sidebar tree lives outside [AppState]: expanding a folder must rebuild the sidebar, not the whole window.
    private val _tree = MutableStateFlow(TreeState())
    val tree: StateFlow<TreeState> = _tree.asStateFlow()

    // The address bar's folder index. Outside [AppState], like the tree, and changed off the UI thread.
    private val _directoryIndex = MutableStateFlow(DirectoryIndex.EMPTY)
    val directoryIndex: StateFlow<DirectoryIndex> = _directoryIndex.asStateFlow()
    private val _directoryIndexing = MutableStateFlow(false)
    val directoryIndexing: StateFlow<Boolean> = _directoryIndexing.asStateFlow()
    private val indexEdits = Dispatchers.Default.limitedParallelism(1)

    // Running file operations. Outside [AppState]: their progress changes many times a second.
    private val _ops = MutableStateFlow<List<OpStatus>>(emptyList())
    val ops: StateFlow<List<OpStatus>> = _ops.asStateFlow()
    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var nextTabId = 1L
    private var opSeq = 0L
    private val opJobs = HashMap<Long, Job>()
    private val loadJobs = HashMap<Long, Job>()
    private var searchJob: Job? = null
    private var searchTabId: Long = -1L
    private val pendingPinOpens = java.util.concurrent.atomic.AtomicInteger(0)
    internal val isOpeningPin: Boolean get() = pendingPinOpens.get() > 0
    private val stale = HashSet<Long>()
    private val undoStack = ArrayDeque<Undo>()
    private val redoStack = ArrayDeque<Undo>()
    private val recentHosts = LinkedHashSet<String>()
    private var hashJob: Job? = null
    private var mediaJob: Job? = null
    private var imageJob: Job? = null
    private var zipVerifyJob: Job? = null
    private var pendingZipAction: (() -> Unit)? = null
    private var pendingZipCancel: (() -> Unit)? = null
    private var pendingZipRemoteStamp: Long? = null
    @Volatile private var stagedRemoteZip: Pair<String, File>? = null
    private val encryptedStagedDirs = java.util.Collections.synchronizedSet(LinkedHashSet<File>())
    private var recentsCache: Pair<Long, List<FileEntry>>? = null
    private val recentsGeneration = java.util.concurrent.atomic.AtomicLong(0L)
    private var oneDriveAuthJob: Job? = null
    private var dropboxAuthJob: Job? = null
    private var directoryIndexJob: Job? = null
    private val directoryIndexGen = java.util.concurrent.atomic.AtomicLong(0L)
    private val lastDirectoryScanCompletedMs = java.util.concurrent.atomic.AtomicLong(-1L)
    internal var directoryScanMinIntervalMs: Long = 60_000L
    internal var directoryScanClockMs: () -> Long = { System.nanoTime() / 1_000_000L }
    private var addressSegmentJob: Job? = null
    private val addressSegmentGen = java.util.concurrent.atomic.AtomicLong(0L)
    private var activeAddressSegmentParent: String? = null
    private val liveListedParents = LinkedHashSet<String>()
    internal var remoteAddressDebounceMs: Long = 200L
    internal var remoteAddressTimeoutMs: Long = 4_000L
    private var returnToSettingsSection: SettingsSection? = null
    internal val isNetworkDiscoveryRunning: Boolean get() = discovery.isStarted
    init {
        com.droid.wayfinder.data.settings.CacheJanitor.registerSession(vmSessionId)
        SharedUi.init()
        // Read here, on the UI thread: the tabs and the tree need the roots at once.
        val roots = loadRoots()
        val pins = settings.pins ?: defaultPins()

        val validSavedPath: (String) -> Boolean = {
            FsPath.isVirtual(it) ||
                (FsPath.isRemote(it) &&
                    (!FsPath.isOneDrive(it) || oneDriveStore.getAccount(it.removePrefix("onedrive://").substringBefore('/')) != null) &&
                    (!FsPath.isDropbox(it) || dropboxStore.getAccount(it.removePrefix("dropbox://").substringBefore('/')) != null)) ||
                File(it).isDirectory || FsPath.zipSplit(it)?.let { z -> File(z.first).isFile } == true
        }
        val savedTabs = settings.tabs.filter(validSavedPath)

        // A requested file opens its enclosing folder with the file selected.
        val startNorm = startPath?.let { FsPath.normalize(it) }
        val startFile = startNorm?.let { fileTarget(it) }
        val start = startFile?.first ?: startNorm?.let { p -> archiveTarget(p) ?: p }
        val startShowsHidden = start != null && (hasHiddenSegment(start) || startFile?.second?.let { hasHiddenSegment(it) } == true)
        val startPaths = when {
            secondaryWindow -> listOf(start ?: primary)
            // A folder passed on the command line (e.g. by xdg-open) opens as a new tab after the restored ones.
            start != null -> savedTabs + start
            else -> savedTabs.ifEmpty { listOf(primary) }
        }
        if (!settings.isColumnVisible(settings.sortKey)) {
            settings.sortKey = SortKey.Name
            settings.sortAsc = true
        }
        val tabs = startPaths.map { newTabState(it) }
        val initialActiveIdx = when {
            secondaryWindow -> 0
            start != null -> tabs.lastIndex
            else -> settings.activeTab
        }.coerceIn(0, tabs.lastIndex)
        val initialVisibility = SharedUi.sidebarVisibility.value
        _state.value = AppState(
            tabs = tabs,
            activeId = tabs[initialActiveIdx].id,
            roots = roots, pins = pins, showHidden = settings.showHidden || startShowsHidden,
            sidebarVisible = settings.sidebarVisible, previewVisible = settings.previewVisible,
            gridSize = settings.gridSize,
            marks = SharedUi.marks.value, zoom = settings.zoom.coerceIn(0.7f, 1.6f), theme = SharedUi.theme.value,
            modifiedColumn = settings.modifiedColumn,
            typeColumn = settings.typeColumn,
            sizeColumn = settings.sizeColumn,
            tagsColumn = settings.tagsColumn,
            permsColumn = settings.permsColumn,
            columnOrder = settings.columnOrder,
            columnWidths = settings.columnWidths,
            statusBarVisible = settings.statusBarVisible,
            secondaryWindow = secondaryWindow,
            oneDriveAccounts = oneDriveStore.accounts(),
            oneDriveDefaultClientId = oneDriveStore.defaultClientId,
            dropboxAccounts = dropboxStore.accounts(),
            dropboxDefaultAppKey = dropboxStore.defaultAppKey,
            sidebarVisibility = initialVisibility,
        )
        refreshMounts()
        if (!secondaryWindow && start != null) persist()
        tabs.forEachIndexed { i, t -> load(t.id, select = startFile?.second?.takeIf { i == initialActiveIdx }) }
        revealInTree(_state.value.active.path)
        roots.firstOrNull()?.let { ensureChildren(it.path) }
        // Scanning the network is on demand: only when a network location is shown.
        _state.value.active.path.let { if (it == FsPath.SMB_ROOT || FsPath.isSmb(it)) discovery.start() }
        viewModelScope.launch {
            discovery.hosts.collect { _state.update { s -> s.copy(network = networkEntries()) } }
        }
        viewModelScope.launch {
            discovery.scanning.collect { sc -> _state.update { s -> s.copy(scanning = sc) } }
        }
        _state.update { it.copy(network = networkEntries()) }
        viewModelScope.launch {
            SharedUi.marks.collect { m ->
                val changed = m != _state.value.marks
                _state.update { it.copy(marks = m) }
                // Starred / tag views list marked items, so they follow changes (also from other windows).
                if (changed) listOfNotNull(_state.value.mainTab, _state.value.secondary)
                    .filter { it.path == FsPath.STARRED_ROOT || FsPath.tagOf(it.path) != null }
                    .forEach { load(it.id, keepSelection = true) }
            }
        }
        viewModelScope.launch { SharedUi.theme.collect { t -> _state.update { it.copy(theme = t) } } }
        viewModelScope.launch { SharedUi.sidebarVisibility.collect { vis -> onSidebarVisibilityUpdated(vis) } }
        watchShownFolders()
        if (!launch.deferBackgroundWork) startBackgroundWork()
    }

    /** Work that nothing on the first frame depends on: cache cleanup, the folder index and the drive watcher. */
    fun startBackgroundWork() {
        if (backgroundWorkStarted) return
        backgroundWorkStarted = true
        // Downloaded network files / extracted archive entries may be sensitive: don't keep them around forever.
        viewModelScope.launch(Dispatchers.IO) { cleanCaches() }
        refreshDirectoryIndex()
        watchDriveFolders()
        refreshDrives()
    }

    /** Reloads the shown folder(s) when another program changes them. */
    private fun watchShownFolders() {
        viewModelScope.launch {
            var watched = emptySet<String>()
            _state.map { s ->
                listOfNotNull(s.mainTab, s.secondary.takeIf { s.dualPane }).map { it.path }
                    .filterTo(HashSet()) { FsPath.isLocalFile(it) }
            }.distinctUntilChanged().collect { folders ->
                // Hidden tabs are no longer watched, so they reload when shown again.
                val left = watched - folders
                _state.value.tabs.filter { it.path in left }.forEach { stale += it.id }
                watched = folders
                withContext(Dispatchers.IO) { folderWatcher.watch(folders) }
            }
        }
    }

    /** Reloads the panes showing [folder] and waits for them, so the watcher can space reloads out. */
    private suspend fun onFolderChanged(folder: String) {
        val s = _state.value
        listOfNotNull(s.mainTab, s.secondary.takeIf { s.dualPane })
            .filter { it.path == folder }
            .map { load(it.id, keepSelection = true); loadJobs[it.id] }
            .forEach { it?.join() }
    }

    /** Folders under which drives and GVfs mounts appear; /run/media/<user> may not exist yet. */
    private fun driveFolders(): Set<String> = buildSet {
        add("/run/media")
        add("/run/media/${System.getProperty("user.name")}")
        System.getenv("XDG_RUNTIME_DIR")?.let { add("$it/gvfs") }
        // A plugged-in drive appears here even when nothing mounts it.
        add("/dev/disk/by-uuid")
    }

    private fun watchDriveFolders() {
        viewModelScope.launch(Dispatchers.IO) { driveWatcher.watch(driveFolders()) }
    }

    /** Unmounts a removable drive or GVfs mount. */
    fun unmount(path: String, label: String) {
        // Drives lsblk knows are unmounted through UDisks, which mounted them; other mounts through GIO.
        val device = blockDevices.firstOrNull { it.mountPoint == path }?.device
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                if (device != null) {
                    com.droid.wayfinder.data.fs.BlockDevices.unmount(device).isSuccess
                } else {
                    runCatching {
                        ProcessBuilder("gio", "mount", "-u", path).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                            .redirectError(ProcessBuilder.Redirect.DISCARD).start().waitFor() == 0
                    }.getOrDefault(false)
                }
            }
            if (ok) {
                leave(path)
                refreshMounts()
                refreshDrives()
                toast(str(com.droid.wayfinder.R.string.toast_disconnected_label, label))
            } else {
                toast("Couldn't eject $label. It may be in use.")
            }
        }
    }

    /** Re-reads the drives off the UI thread, then the sidebar roots. */
    private fun refreshDrives() {
        viewModelScope.launch { applyDrives(withContext(Dispatchers.IO) { com.droid.wayfinder.data.fs.BlockDevices.list() }) }
    }

    private suspend fun applyDrives(drives: List<com.droid.wayfinder.data.fs.BlockDevice>) {
        blockDevices = drives
        _state.update { it.copy(unmountedDrives = drives.filter { drive -> drive.mountPoint == null }) }
        // Waits, so a drive just mounted is a sidebar root before its tab opens.
        refreshMounts().join()
    }

    /** Mounts [drive] as Dolphin does: the desktop's Polkit agent may ask for a password. Then opens it in this tab. */
    fun mountDrive(drive: com.droid.wayfinder.data.fs.BlockDevice) {
        if (_state.value.mountingDrive != null) return
        _state.update { it.copy(mountingDrive = drive.device) }
        viewModelScope.launch {
            val remembered = drive.key in settings.readOnlyDrives
            val result = withContext(Dispatchers.IO) {
                com.droid.wayfinder.data.fs.BlockDevices.mountWithFallback(drive.device, readOnlyFirst = remembered) {
                    // The second password prompt is ours: say why.
                    viewModelScope.launch { toast(str(com.droid.wayfinder.R.string.drive_retry_read_only), key = "drive-retry", durationMs = MOUNT_TOAST_MS) }
                }
            }
            result.onSuccess { mounted ->
                settings.readOnlyDrives = with(com.droid.wayfinder.data.fs.ReadOnlyDrives) {
                    if (mounted.readOnly) add(settings.readOnlyDrives, drive.key) else remove(settings.readOnlyDrives, drive.key)
                }
            }
            _state.update { it.copy(mountingDrive = null) }
            result.onFailure { e -> toast(mountFailure(drive, e.message.orEmpty()), durationMs = MOUNT_TOAST_MS) }
            // Re-read first, so the drive is a sidebar root before the tab opens it.
            applyDrives(withContext(Dispatchers.IO) { com.droid.wayfinder.data.fs.BlockDevices.list() })
            result.onSuccess { mounted ->
                if (mounted.readOnly) toast(str(com.droid.wayfinder.R.string.drive_opened_read_only, drive.displayName), durationMs = MOUNT_TOAST_MS)
                navigate(mounted.mountPoint)
            }
        }
    }

    /** True when [path] is where a drive from lsblk is mounted. */
    fun isDriveMount(path: String): Boolean = blockDevices.any { it.mountPoint == path }

    /** Unmounts a drive that was opened read-only and mounts it again read-write (after Windows was shut down fully). */
    fun reopenReadWrite(path: String) {
        val drive = blockDevices.firstOrNull { it.mountPoint == path } ?: return
        settings.readOnlyDrives = com.droid.wayfinder.data.fs.ReadOnlyDrives.remove(settings.readOnlyDrives, drive.key)
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { com.droid.wayfinder.data.fs.BlockDevices.unmount(drive.device).isSuccess }
            if (!ok) { toast("Couldn't close ${drive.displayName}. It may be in use."); return@launch }
            leave(path)
            applyDrives(withContext(Dispatchers.IO) { com.droid.wayfinder.data.fs.BlockDevices.list() })
            blockDevices.firstOrNull { it.device == drive.device }?.let { mountDrive(it) }
        }
    }

    // NTFS that Windows left hibernated (Fast Startup) refuses to mount: say how to fix it.
    private fun mountFailure(drive: com.droid.wayfinder.data.fs.BlockDevice, reason: String): String {
        val hint = if (drive.fsType == "ntfs" && com.droid.wayfinder.data.fs.BlockDevices.shouldRetryReadOnly(reason)) {
            " If Windows uses Fast Startup, shut Windows down fully first."
        } else {
            ""
        }
        return "Couldn't mount ${drive.displayName}: $reason.$hint"
    }

    /** Removes cached downloads (opened files) older than TTL, and sweeps orphaned encrypted staging. */
    private fun cleanCaches() {
        com.droid.wayfinder.data.settings.CacheJanitor.sweepOrphanedEncryptedStaging(AppDirs.cache)
        com.droid.wayfinder.data.settings.CacheJanitor.pruneStaleCaches(AppDirs.cache)
    }

    private fun trackEncryptedStagedFile(dir: File) {
        encryptedStagedDirs += dir
    }

    private fun clearStagedRemoteZip() {
        val prev = stagedRemoteZip
        stagedRemoteZip = null
        prev?.second?.let { runCatching { it.delete() } }
    }

    private fun wipeEncryptedStagedFiles() {
        clearStagedRemoteZip()
        val dirs = synchronized(encryptedStagedDirs) { encryptedStagedDirs.toList().also { encryptedStagedDirs.clear() } }
        for (dir in dirs) {
            runCatching { FileInfo.deleteTree(dir) }
        }
        // Unregister and delete only this window's encrypted staging subtrees so sibling desktop
        // windows remain undisturbed.
        runCatching { com.droid.wayfinder.data.settings.CacheJanitor.unregisterSession(AppDirs.cache, vmSessionId) }
    }

    override fun onCleared() {
        folderWatcher.close()
        driveWatcher.close()
        SharedDiscovery.release()
        zipVerifyJob?.cancel()
        zipVerifyJob = null
        pendingZipAction = null
        pendingZipCancel = null
        pendingZipRemoteStamp = null
        repo.zip.clearAllPasswords()
        wipeEncryptedStagedFiles()
        oneDriveAuthJob?.cancel()
        oneDriveAuthJob = null
        dropboxAuthJob?.cancel()
        dropboxAuthJob = null
        directoryIndexGen.incrementAndGet()
        directoryIndexJob?.cancel()
        directoryIndexJob = null
        addressSegmentGen.incrementAndGet()
        addressSegmentJob?.cancel()
        addressSegmentJob = null
    }

    // ---------------------------------------------------------------- setup helpers

    /** Sidebar roots: Home, the whole file system, removable drives, and GVfs mounts (SMB, MTP phones, …). */
    private fun loadRoots(): List<RootVolume> = buildList {
        add(RootVolume(primary, "Home", removable = false))
        add(RootVolume("/", "File System", removable = false))
        val user = System.getProperty("user.name")
        File("/run/media/$user").listFiles()?.filter { it.isDirectory }?.sortedBy { it.name }?.forEach {
            add(RootVolume(it.path, it.name, removable = true))
        }
        System.getenv("XDG_RUNTIME_DIR")?.let { File(it, "gvfs") }?.listFiles()?.filter { it.isDirectory }
            ?.sortedBy { it.name }?.forEach { add(RootVolume(it.path, GvfsNames.label(it.name), removable = true)) }
        // Drives mounted somewhere else, such as /etc/fstab mounts under /mnt. Ours under /run/media/<user> are
        // listed above; other users' (/run/media/<someone>) can't be opened, so they are skipped.
        val listed = map { it.path }.toHashSet()
        blockDevices.forEach { drive ->
            val at = drive.mountPoint ?: return@forEach
            if (at !in listed && !at.startsWith("/run/media/")) add(RootVolume(at, drive.displayName, removable = false))
        }
    }

    private fun freeSpaceLabel(path: String): String? =
        FileInfo.space(path)?.let { "${it.free / (1024L * 1024 * 1024)} GB free" }

    /** Reads free space off the UI thread: a hung mount must not freeze the window. GVfs mounts have none. */
    private fun refreshFreeSpace(roots: List<RootVolume>) {
        val gvfs = System.getenv("XDG_RUNTIME_DIR")?.let { "$it/gvfs/" }
        roots.filter { gvfs == null || !it.path.startsWith(gvfs) }.forEach { root ->
            viewModelScope.launch {
                val label = withContext(Dispatchers.IO) { freeSpaceLabel(root.path) }
                _state.update { s -> s.copy(roots = s.roots.map { if (it.path == root.path) it.copy(subtitle = label) else it }) }
            }
        }
    }

    private fun defaultPins(): List<String> =
        listOf("Desktop", "Documents", "Downloads", "Music", "Pictures", "Videos")
            .map { File(primary, it) }.filter { it.isDirectory }.map { it.path }

    private fun newTabState(path: String) = TabState(
        id = nextTabId++, path = FsPath.normalize(path),
        viewMode = settings.viewMode, sortKey = settings.sortKey, sortAsc = settings.sortAsc,
        recentsNowMs = System.currentTimeMillis(),
    )

    /** Saved (mounted) servers for the sidebar's "Network & cloud" section. */
    private fun computeMounts(saved: List<SavedServer>): List<Mount> =
        saved.filter { it.mounted }.map { sv ->
            Mount(sv.rootPath, sv.label, "${sv.protocol.label}${if (sv.user.isNotEmpty() && !sv.guest) " · ${sv.user}" else ""}", sv.key)
        }

    /** Saved servers and accounts at once; the drives are read off the UI thread, and the returned job ends then. */
    private fun refreshMounts(): Job {
        val saved = servers.saved()
        val currentMounts = computeMounts(saved)
        val persistedPins = settings.pins
        _state.update { it.copy(
            pins = persistedPins ?: it.pins,
            savedServers = saved,
            mounts = currentMounts,
            network = networkEntries(saved, currentMounts),
            oneDriveAccounts = oneDriveStore.accounts(),
            oneDriveDefaultClientId = oneDriveStore.defaultClientId,
            dropboxAccounts = dropboxStore.accounts(),
            dropboxDefaultAppKey = dropboxStore.defaultAppKey,
        ) }
        return viewModelScope.launch {
            val updatedRoots = withContext(rootsDispatcher) { loadRoots() } // drives and mounts can appear at any time
            _state.update {
                // Keep the free space already shown until the new value arrives.
                it.copy(roots = updatedRoots.map { root -> root.copy(subtitle = it.roots.firstOrNull { old -> old.path == root.path }?.subtitle) })
            }
            refreshFreeSpace(updatedRoots)
        }
    }

    /** The Network root listing: mounts first, then servers seen this session or found on the LAN. */
    private fun networkEntries(
        saved: List<SavedServer> = servers.saved(),
        activeMounts: List<Mount> = computeMounts(saved),
    ): List<FileEntry> {
        val mounts = activeMounts.map { FileEntry(it.path, it.label, true, isServer = true, subtitle = it.subtitle) }
        val map = LinkedHashMap<String, FileEntry>()
        saved.filter { it.protocol == Protocol.SMB }.forEach { sv ->
            val authority = sv.address.authority
            map[authority] = FileEntry("smb://$authority", authority, true, isServer = true)
        }
        recentHosts.forEach { h -> map.putIfAbsent(h, FileEntry("smb://$h", h, true, isServer = true)) }
        discovery.hosts.value.forEach { d ->
            val existing = map[d.address]
            if (existing == null || existing.name == existing.path.removePrefix("smb://")) {
                map[d.address] = FileEntry("smb://${d.address}", d.label, true, isServer = true, subtitle = d.address.takeIf { it != d.label })
            }
        }
        val mountPaths = mounts.mapTo(HashSet()) { it.path }
        return mounts + map.values.filter { it.path !in mountPaths }.sortedWith { a, b -> naturalCompare(a.name, b.name) }
    }

    private fun updateTab(id: Long, f: (TabState) -> TabState) =
        _state.update { s ->
            s.copy(
                tabs = s.tabs.map { if (it.id == id) f(it) else it },
                secondary = s.secondary?.let { if (it.id == id) f(it) else it },
            )
        }

    private val tab: TabState get() = _state.value.active
    private val hidden: Boolean get() = _state.value.showHidden

    private fun emit(e: UiEvent) { _events.tryEmit(e) }
    private fun toast(msg: String, undo: Boolean = false, key: String? = null, durationMs: Long? = null) =
        emit(UiEvent.Toast(msg, undo, key, durationMs))
    internal fun str(@androidx.annotation.StringRes id: Int, vararg args: Any): String =
        getString(id, *args)
    internal fun icuStr(@androidx.annotation.StringRes id: Int, vararg args: Any): String = icuString(id, *args)

    private fun cancelSearchIfForTabs(ids: Collection<Long>) {
        if (searchTabId in ids) {
            searchJob?.cancel()
            searchJob = null
            searchTabId = -1L
        }
    }

    private fun persist() {
        if (secondaryWindow) return
        val s = _state.value
        settings.tabs = s.tabs.map { it.path }
        settings.activeTab = s.tabs.indexOfFirst { it.id == s.activeId }.coerceAtLeast(0)
    }

    // ---------------------------------------------------------------- loading

    /** Loads the listing of tab [id]; [select] (a child path) is selected and focused once loaded. */
    private fun load(
        id: Long,
        keepSelection: Boolean = false,
        select: String? = null,
        recordRecent: Boolean = false,
    ) {
        val path = _state.value.tabById(id)?.path ?: return
        loadJobs[id]?.cancel()
        stale.remove(id)
        if (path == FsPath.RECENTS_ROOT) {
            loadRecents(id, keepSelection, select)
            return
        }
        updateTab(id) { it.copy(loading = true, error = null) }
        loadJobs[id] = viewModelScope.launch {
            try {
                val list = StartupListing.take(path) ?: withContext(Dispatchers.IO) { listAny(path) }
                withContext(Dispatchers.Default) { primeVisibleEntries(id, path, list) }
                if (recordRecent && _state.value.tabById(id)?.path == path) {
                    noteRecent(path)
                }
                updateTab(id) { t -> applyLoadedEntries(t, path, list, stillLoading = false, keepSelection = keepSelection, select = select) }
                // After the listing is up, so it never waits for the index.
                if (!FsPath.isVirtual(path) && !FsPath.isZip(path) && !trash.isInTrash(path)) {
                    editIndex { index, roots -> if (isWithinKnownRoots(path, roots)) index.withChildDirectories(path, list, roots) else index }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: RemoteAuthException) {
                updateTab(id) { if (it.path == path) it.copy(loading = false, entries = emptyList(), error = TabError(e.message ?: "Sign in required", e.host)) else it }
                if (tab.id == id) promptAuth(e.host)
            } catch (e: Exception) {
                updateTab(id) { if (it.path == path) it.copy(loading = false, entries = emptyList(), error = TabError(e.message ?: "Couldn't open this folder")) else it }
            }
        }
    }

    // Sorts a new listing off the UI thread, so the first call from the UI is a cache hit (see VisibleEntriesMemo).
    private fun primeVisibleEntries(id: Long, path: String, list: List<FileEntry>) {
        if (path == FsPath.RECENTS_ROOT) return
        val s = _state.value
        s.tabById(id)?.copy(path = path, entries = list, searchResults = null)?.visibleEntries(s.showHidden)
    }

    internal fun hasCachedRecents(now: Long = System.currentTimeMillis()): Boolean =
        freshCachedRecents(now) != null

    private fun freshCachedRecents(now: Long = System.currentTimeMillis()): List<FileEntry>? =
        recentsCache?.takeIf { now - it.first < RECENTS_CACHE_TTL_MS }?.second

    private fun invalidateRecentsCache() {
        recentsGeneration.incrementAndGet()
        recentsCache = null
    }

    @androidx.annotation.VisibleForTesting
    internal fun putRecentsCacheForTest(timestampMs: Long, entries: List<FileEntry>) {
        recentsCache = timestampMs to entries
    }

    @androidx.annotation.VisibleForTesting
    internal fun bumpRecentsGenerationForTest(): Long = recentsGeneration.incrementAndGet()

    private fun applyLoadedEntries(
        t: TabState,
        expectedPath: String,
        list: List<FileEntry>,
        stillLoading: Boolean,
        keepSelection: Boolean,
        select: String?,
        nowMs: Long = System.currentTimeMillis(),
    ): TabState {
        if (t.path != expectedPath) return t
        val base = t.copy(
            entries = list,
            loading = stillLoading,
            error = null,
            recentsNowMs = if (expectedPath == FsPath.RECENTS_ROOT) nowMs else t.recentsNowMs,
        )
        val validPaths = if (expectedPath == FsPath.RECENTS_ROOT) {
            base.visible(hidden, nowMs).mapTo(HashSet()) { it.path }
        } else {
            val paths = list.mapTo(HashSet()) { it.path }
            t.searchResults?.let { sr ->
                HashSet<String>(paths.size + sr.size).apply {
                    addAll(paths)
                    sr.forEach { add(it.path) }
                }
            } ?: paths
        }
        val sel = select?.takeIf { it in validPaths }
        return base.copy(
            selection = if (sel != null) setOf(sel) else if (keepSelection) t.selection.filterTo(HashSet()) { it in validPaths } else emptySet(),
            focused = sel ?: t.focused?.takeIf { keepSelection && it in validPaths },
            anchor = sel ?: t.anchor?.takeIf { keepSelection && it in validPaths },
        )
    }

    /**
     * Loads `recents://` with a 3-tier fast path:
     *  1. Warm [recentsCache] (within [RECENTS_CACHE_TTL_MS]) renders cached entries immediately on the main thread.
     *  2. Cold/expired cache prunes deleted items from the shown list right away.
     *  3. Runs a pruned single-syscall NIO scan of the user's standard folders on IO.
     */
    private fun loadRecents(id: Long, keepSelection: Boolean = false, select: String? = null) {
        val initialNow = System.currentTimeMillis()
        val cached = freshCachedRecents(initialNow)
        val gen = recentsGeneration.get()
        updateTab(id) { cur ->
            if (cached != null && cur.entries.isEmpty()) {
                applyLoadedEntries(cur, FsPath.RECENTS_ROOT, cached, stillLoading = true, keepSelection = keepSelection, select = select, nowMs = initialNow)
            } else if (keepSelection) {
                cur.copy(loading = true, error = null, recentsNowMs = initialNow)
            } else {
                cur.copy(loading = true, error = null, selection = emptySet(), focused = null, anchor = null, recentsNowMs = initialNow)
            }
        }
        loadJobs[id] = viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                val since = now - RECENT_DAYS * 24L * 3600 * 1000
                val rootPaths = defaultPins()
                val skipFn: (File) -> Boolean = { trash.isInTrash(it.path) }

                val prevEntries = _state.value.tabById(id)?.entries.orEmpty()
                if (cached == null && prevEntries.isNotEmpty()) {
                    val surviving = withContext(Dispatchers.IO) {
                        prevEntries.filter { RecentFiles.isValidRegularFileNoFollow(it.path) && !skipFn(File(it.path)) }
                    }
                    val tier2Entries = RecentFiles.merge(surviving, emptyList(), limitPerCategory = 200)
                    val midNow = System.currentTimeMillis()
                    updateTab(id) { cur ->
                        applyLoadedEntries(cur, FsPath.RECENTS_ROOT, tier2Entries, stillLoading = true, keepSelection = true, select = select, nowMs = midNow)
                    }
                }

                val merged = withContext(Dispatchers.IO) {
                    val ctx = kotlin.coroutines.coroutineContext
                    val scanned = RecentFiles.scan(
                        roots = rootPaths,
                        since = since,
                        limit = 200,
                        perCategory = true,
                        privateDirs = emptyList(),
                        skip = skipFn,
                        isActive = { ctx.isActive },
                    )
                    RecentFiles.merge(desktopRecents(since), scanned, limitPerCategory = 200)
                }
                val endNow = System.currentTimeMillis()
                if (recentsGeneration.get() == gen) {
                    recentsCache = endNow to merged
                }
                updateTab(id) { cur ->
                    applyLoadedEntries(
                        cur,
                        FsPath.RECENTS_ROOT,
                        merged,
                        stillLoading = false,
                        keepSelection = true,
                        select = select,
                        nowMs = endNow,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateTab(id) { if (it.path == FsPath.RECENTS_ROOT) it.copy(loading = false, error = TabError(e.message ?: "Couldn't open Recents")) else it }
            }
        }
    }

    /** Lists real folders, archives and the virtual collections (Recents, Starred, color tags). */
    private suspend fun listAny(path: String, fresh: Boolean = false): List<FileEntry> = when {
        path == FsPath.RECENTS_ROOT -> recents(fresh)
        path == FsPath.STARRED_ROOT -> statAll(_state.value.marks.starred)
        FsPath.tagOf(path) != null -> statAll(_state.value.marks.pathsWith(FsPath.tagOf(path)!!))
        else -> repo.list(path)
    }

    private fun statAll(paths: Collection<String>): List<FileEntry> =
        paths.mapNotNull { p -> try { repo.fs(p).stat(p) } catch (_: Exception) { null } }

    /** Files other applications recorded as recently used. */
    private fun desktopRecents(since: Long): List<FileEntry> {
        val list = File(AppDirs.home, ".local/share/recently-used.xbel")
        if (!list.isFile) return emptyList()
        return list.inputStream().use { RecentlyUsedXbel.parse(it) }
            .filter { it.modified >= since && RecentFiles.isValidRegularFileNoFollow(it.path) && !trash.isInTrash(it.path) }
            .mapNotNull { runCatching { repo.fs(it.path).stat(it.path) }.getOrNull() }
    }

    /** Recently modified files in the standard home folders (pruned scan, cached for a short while). */
    private suspend fun recents(fresh: Boolean): List<FileEntry> {
        val now = System.currentTimeMillis()
        if (!fresh) {
            freshCachedRecents(now)?.let { list ->
                return list.filter { RecentFiles.isValidRegularFileNoFollow(it.path) }
            }
        }
        val gen = recentsGeneration.get()
        val ctx = kotlin.coroutines.coroutineContext
        val since = now - RECENT_DAYS * 24L * 3600 * 1000
        val scanned = RecentFiles.scan(
            roots = defaultPins(),
            since = since,
            limit = 200,
            perCategory = true,
            privateDirs = emptyList(),
            skip = { trash.isInTrash(it.path) },
            isActive = { ctx.isActive },
        )
        val list = RecentFiles.merge(desktopRecents(since), scanned, limitPerCategory = 200)
        if (recentsGeneration.get() == gen) {
            recentsCache = System.currentTimeMillis() to list
        }
        return list
    }

    private fun promptAuth(host: String) {
        if (FsPath.isOneDrive(host)) {
            if (_state.value.dialog is Dialog.ConnectOneDrive) return
            val accId = host.removePrefix("onedrive://").substringBefore('/').takeIf { it.isNotBlank() }
            showConnectOneDriveDialog(accId)
            return
        }
        if (FsPath.isDropbox(host)) {
            if (_state.value.dialog is Dialog.ConnectDropbox) return
            val accId = host.removePrefix("dropbox://").substringBefore('/').takeIf { it.isNotBlank() }
            showConnectDropboxDialog(accId)
            return
        }
        if (_state.value.dialog is Dialog.SmbAuth) return
        val saved = servers.get(host)
        _state.update { it.copy(dialog = Dialog.SmbAuth(host, saved?.user.orEmpty(), saved?.domain.orEmpty())) }
    }

    fun refresh() {
        val t = tab
        if (t.path == FsPath.SMB_ROOT) {
            if (!discovery.isStarted) discovery.start()
            discovery.scan(force = true)
        }
        if (t.path == FsPath.RECENTS_ROOT) invalidateRecentsCache()
        refreshDirectoryIndex()
        load(t.id, keepSelection = true)
        _tree.update { t -> t.copy(children = t.children.filterKeys { it in t.expanded }) }
        _tree.value.expanded.forEach { ensureChildren(it, force = true) }
    }

    fun refreshAll() {
        invalidateRecentsCache()
        refreshMounts()
        refreshDirectoryIndex(force = false)
        val s = _state.value
        s.tabs.filter { it.id != s.activeId && (!s.dualPane || it.id != s.secondary?.id) }.forEach {
            loadJobs.remove(it.id)?.cancel()
            stale += it.id
        }
        load(s.activeId, keepSelection = true)
        if (s.dualPane) s.secondary?.let { load(it.id, keepSelection = true) }
        _tree.value.expanded.forEach { ensureChildren(it, force = true) }
    }

    // ---------------------------------------------------------------- tabs

    fun newTab(path: String? = null, activate: Boolean = true) {
        val t = newTabState(path ?: roots().first().path)
        if (activate) cancelAddressAutocomplete()
        _state.update { s ->
            val idx = (s.tabs.indexOfFirst { it.id == s.activeId } + 1).coerceIn(0, s.tabs.size)
            s.copy(
                tabs = s.tabs.toMutableList().also { it.add(if (activate) idx else s.tabs.size, t) },
                activeId = if (activate) t.id else s.activeId,
                rightActive = if (activate) false else s.rightActive,
                addressEditing = if (activate) false else s.addressEditing,
                addressTabCompletable = if (activate) false else s.addressTabCompletable,
            )
        }
        load(t.id); persist()
        if (activate) revealInTree(t.path)
    }

    fun newTabAfter(anchorTabId: Long, path: String? = null, activate: Boolean = true) {
        val t = newTabState(path ?: roots().first().path)
        if (activate) cancelAddressAutocomplete()
        _state.update { s ->
            val anchorIdx = s.tabs.indexOfFirst { it.id == anchorTabId }
            val insertAt = if (anchorIdx >= 0) anchorIdx + 1 else (s.tabs.indexOfFirst { it.id == s.activeId } + 1).coerceIn(0, s.tabs.size)
            s.copy(
                tabs = s.tabs.toMutableList().also { it.add(insertAt.coerceIn(0, s.tabs.size), t) },
                activeId = if (activate) t.id else s.activeId,
                rightActive = if (activate) false else s.rightActive,
                addressEditing = if (activate) false else s.addressEditing,
                addressTabCompletable = if (activate) false else s.addressTabCompletable,
            )
        }
        load(t.id); persist()
        if (activate) revealInTree(t.path)
    }

    private fun roots() = _state.value.roots

    fun duplicateTab(id: Long) {
        val s = _state.value
        val srcIdx = s.tabs.indexOfFirst { it.id == id }
        if (srcIdx < 0) return
        val src = s.tabs[srcIdx]
        val dup = newTabState(src.path).copy(
            back = src.back,
            forward = src.forward,
            viewMode = src.viewMode,
            sortKey = src.sortKey,
            sortAsc = src.sortAsc,
            recentsFilter = src.recentsFilter,
            recentsNowMs = src.recentsNowMs,
        )
        cancelAddressAutocomplete()
        _state.update { st ->
            val curIdx = st.tabs.indexOfFirst { it.id == id }
            val insertAt = if (curIdx >= 0) curIdx + 1 else st.tabs.size
            st.copy(
                tabs = st.tabs.toMutableList().also { it.add(insertAt.coerceIn(0, st.tabs.size), dup) },
                activeId = dup.id,
                rightActive = false,
                addressEditing = false,
                addressTabCompletable = false,
            )
        }
        load(dup.id); persist()
        revealInTree(dup.path)
    }

    /** [reopenable] = false keeps the tab out of "Reopen closed tab" (tabs the app opened for itself). */
    fun closeTab(id: Long, reopenable: Boolean = true) {
        val s = _state.value
        if (s.dualPane && s.secondary?.id == id) {
            val sec = s.secondary
            loadJobs.remove(sec.id)?.cancel()
            cancelSearchIfForTabs(listOf(sec.id))
            _state.update {
                it.copy(
                    dualPane = false,
                    secondary = null,
                    rightActive = false,
                    closedTabs = if (reopenable) (it.closedTabs + sec.path).takeLast(20) else it.closedTabs,
                )
            }
            revealInTree(_state.value.active.path)
            return
        }
        if (s.tabs.size <= 1) {
            val sec = s.secondary?.takeIf { s.dualPane }
            if (sec != null) {
                val closing = s.tabs.firstOrNull()
                closing?.let {
                    loadJobs.remove(it.id)?.cancel()
                    cancelSearchIfForTabs(listOf(it.id))
                }
                _state.update {
                    it.copy(
                        tabs = listOf(sec),
                        activeId = sec.id,
                        dualPane = false,
                        secondary = null,
                        rightActive = false,
                        closedTabs = if (reopenable && closing != null) (it.closedTabs + closing.path).takeLast(20) else it.closedTabs,
                    )
                }
                activateStale(sec.id); persist(); revealInTree(sec.path)
                return
            }
            emit(UiEvent.Finish)
            return
        }
        val idx = s.tabs.indexOfFirst { it.id == id }
        if (idx < 0) return
        val closing = s.tabs[idx]
        loadJobs.remove(id)?.cancel()
        cancelSearchIfForTabs(listOf(id))
        val wasActive = s.activeId == id && !s.rightActive
        if (wasActive) cancelAddressAutocomplete()
        val remaining = s.tabs.filter { it.id != id }
        _state.update {
            it.copy(
                tabs = remaining,
                activeId = if (it.activeId == id) remaining[idx.coerceAtMost(remaining.lastIndex)].id else it.activeId,
                closedTabs = if (reopenable) (it.closedTabs + closing.path).takeLast(20) else it.closedTabs,
                addressEditing = if (wasActive) false else it.addressEditing,
                addressTabCompletable = if (wasActive) false else it.addressTabCompletable,
            )
        }
        activateStale(_state.value.activeId); persist()
    }

    fun closeOtherTabs(id: Long) {
        val s = _state.value
        val keep = s.tabs.firstOrNull { it.id == id } ?: return
        val others = s.tabs.filter { it.id != id }
        if (others.isEmpty()) return
        val closedIds = others.map { it.id }
        closedIds.forEach { loadJobs.remove(it)?.cancel() }
        cancelSearchIfForTabs(closedIds)
        val switched = s.activeId != id
        if (switched) cancelAddressAutocomplete()
        _state.update {
            it.copy(
                tabs = listOf(keep),
                activeId = id,
                rightActive = false,
                closedTabs = (it.closedTabs + others.map { t -> t.path }).takeLast(20),
                addressEditing = if (switched) false else it.addressEditing,
                addressTabCompletable = if (switched) false else it.addressTabCompletable,
            )
        }
        activateStale(id); persist(); revealInTree(keep.path)
    }

    fun closeTabsToRight(id: Long) {
        val s = _state.value
        val idx = s.tabs.indexOfFirst { it.id == id }
        if (idx < 0 || idx >= s.tabs.lastIndex) return
        val closing = s.tabs.subList(idx + 1, s.tabs.size)
        val closedIds = closing.map { it.id }
        closedIds.forEach { loadJobs.remove(it)?.cancel() }
        cancelSearchIfForTabs(closedIds)
        val remaining = s.tabs.subList(0, idx + 1)
        val nextActive = if (remaining.any { it.id == s.activeId }) s.activeId else id
        if (nextActive != s.activeId) cancelAddressAutocomplete()
        _state.update {
            it.copy(
                tabs = remaining,
                activeId = nextActive,
                rightActive = if (nextActive != s.activeId) false else it.rightActive,
                closedTabs = (it.closedTabs + closing.map { t -> t.path }).takeLast(20),
                addressEditing = if (nextActive != s.activeId) false else it.addressEditing,
                addressTabCompletable = if (nextActive != s.activeId) false else it.addressTabCompletable,
            )
        }
        activateStale(nextActive); persist(); revealInTree(_state.value.active.path)
    }

    fun reopenClosedTab() {
        val p = _state.value.closedTabs.lastOrNull() ?: return
        _state.update { it.copy(closedTabs = it.closedTabs.dropLast(1)) }
        newTab(p)
    }

    fun selectTab(id: Long) {
        val s = _state.value
        if (s.tabs.none { it.id == id }) return
        val changed = s.activeId != id || s.rightActive
        if (changed) cancelAddressAutocomplete()
        _state.update {
            it.copy(
                activeId = id,
                rightActive = false,
                addressEditing = if (changed) false else it.addressEditing,
                addressTabCompletable = if (changed) false else it.addressTabCompletable,
            )
        }
        activateStale(id); persist(); revealInTree(tab.path)
    }

    private fun activateStale(id: Long) { if (id in stale) load(id, keepSelection = true) }

    fun cycleTab(delta: Int) {
        val s = _state.value
        if (s.tabs.isEmpty()) return
        val i = s.tabs.indexOfFirst { it.id == s.activeId }.coerceAtLeast(0)
        selectTab(s.tabs[(i + delta).mod(s.tabs.size)].id)
    }

    fun selectTabIndex(i: Int) {
        val s = _state.value
        selectTab(if (i == 8) s.tabs.last().id else s.tabs.getOrNull(i)?.id ?: return)
    }

    fun moveTabBy(id: Long, delta: Int) {
        val i = _state.value.tabs.indexOfFirst { it.id == id }
        if (i >= 0) moveTab(i, i + delta)
    }

    fun moveTabToEdge(id: Long, toEnd: Boolean) {
        val s = _state.value
        val i = s.tabs.indexOfFirst { it.id == id }
        if (i >= 0) moveTab(i, if (toEnd) s.tabs.lastIndex else 0)
    }

    fun moveTab(from: Int, to: Int) {
        _state.update { s ->
            if (from !in s.tabs.indices || to !in s.tabs.indices || from == to) s
            else s.copy(tabs = s.tabs.toMutableList().also { it.add(to, it.removeAt(from)) })
        }
        persist()
    }

    /** Re-attaches [id] at [slotInRemaining] (`0..remainingCount`) inside this window's tab strip. */
    fun moveTabToInsertionSlot(id: Long, slotInRemaining: Int) {
        _state.update { s ->
            val curIdx = s.tabs.indexOfFirst { it.id == id }
            if (curIdx < 0) return@update s
            val list = s.tabs.toMutableList()
            val item = list.removeAt(curIdx)
            list.add(slotInRemaining.coerceIn(0, list.size), item)
            s.copy(tabs = list, activeId = id, rightActive = false)
        }
        persist(); revealInTree(tab.path)
    }

    // ---------------------------------------------------------------- dual pane

    fun toggleDualPane() {
        val s = _state.value
        if (s.dualPane) {
            if (s.rightActive) cancelAddressAutocomplete()
            _state.update {
                it.copy(
                    dualPane = false,
                    rightActive = false,
                    addressEditing = if (s.rightActive) false else it.addressEditing,
                    addressTabCompletable = if (s.rightActive) false else it.addressTabCompletable,
                )
            }
            revealInTree(tab.path)
            return
        }
        val sec = s.secondary ?: newTabState(s.mainTab.path).also { _state.update { st -> st.copy(secondary = it) } }
        _state.update { it.copy(dualPane = true) }
        load(sec.id, keepSelection = true)
    }

    /** Focuses the left (false) or right (true) pane. */
    fun activatePane(right: Boolean) {
        val s = _state.value
        if (!s.dualPane || s.rightActive == right) return
        cancelAddressAutocomplete()
        _state.update { it.copy(rightActive = right, quickLook = null, addressEditing = false, addressTabCompletable = false) }
        revealInTree(tab.path)
    }

    fun switchPane() = activatePane(!_state.value.rightActive)

    /** F5 / F6 in dual-pane mode: copy or move the selection to the other pane's folder. */
    fun transferToOtherPane(move: Boolean) {
        val other = _state.value.otherPane ?: return
        val dest = other.path
        val sources = selectionPaths().filter { !FsPath.isVirtual(it) }
        if (sources.isEmpty()) { toast("Select items to ${if (move) "move" else "copy"}"); return }
        if (FsPath.isReadOnly(dest) || trash.isInTrash(dest) || dest == tab.path) { toast("Can't ${if (move) "move" else "copy"} there"); return }
        if (move && sources.any { trash.isInTrash(it) }) { toast("Can't move items out of Trash"); return }
        transferWithPrompt(sources, dest, move && sources.none { FsPath.isZip(it) })
    }

    // ---------------------------------------------------------------- navigation

    fun navigate(path: String, id: Long = tab.id, select: String? = null) {
        var p = FsPath.normalize(path)
        var sel = select
        var requestedFile: String? = null
        // Asked to open a file: open the folder that contains it, with the file selected.
        fileTarget(p)?.let { (folder, file) -> p = folder; sel = file; requestedFile = file }
            ?: archiveTarget(p)?.let { p = it }
        if (p != FsPath.TRASH_ROOT && trash.isInTrash(p)) {
            val outer = FsPath.zipSplit(p)?.takeIf { it.second.isEmpty() }?.first ?: p
            if (!trash.isTopLevelItem(outer) && !trash.isNestedItem(outer)) {
                p = FsPath.TRASH_ROOT
            }
        }
        revealHiddenFor(p, requestedFile)
        if ((p == FsPath.SMB_ROOT || FsPath.isSmb(p)) && !discovery.isStarted) {
            discovery.start()
            if (p == FsPath.SMB_ROOT) discovery.scan(force = true)
        }
        updateTab(id) { it.navigatedTo(p) }
        load(id, select = sel, recordRecent = true); persist()
        if (id == tab.id) revealInTree(p)
        cancelAddressAutocomplete()
        _state.update { it.copy(addressEditing = false, addressTabCompletable = false, compactSidebarOpen = false) }
    }

    /** Opens a location requested by another app (folder, archive, or file) in the active tab. */
    fun openExternalPath(path: String) {
        if (path.isBlank() || path.contains('\u0000')) return
        navigate(path)
    }

    /**
     * If [p] points at a local file rather than a folder, returns the enclosing folder and the file.
     * Browsable archives, folders and virtual or remote locations return null.
     */
    private fun fileTarget(p: String): Pair<String, String>? {
        if (FsPath.isVirtual(p) || !FsPath.isLocalFile(p)) return null
        if (!File(p).isFile || FsPath.isSupportedArchiveName(FsPath.name(p))) return null
        if (trash.isTopLevelItem(p)) return FsPath.TRASH_ROOT to p
        val parent = FsPath.parent(p) ?: return null
        return parent to p
    }

    /** A local archive file path opens as its browsable root. */
    private fun archiveTarget(p: String): String? =
        p.takeIf {
            FsPath.isLocalFile(it) && FsPath.isSupportedArchiveName(FsPath.name(it)) &&
                runCatching {
                    java.nio.file.Files.isRegularFile(
                        java.nio.file.Paths.get(it),
                        java.nio.file.LinkOption.NOFOLLOW_LINKS,
                    )
                }.getOrDefault(false)
        }?.let { FsPath.zipRoot(it) }

    /** True when [p] goes through a hidden (dot) folder or names a hidden file. */
    internal fun hasHiddenSegment(p: String): Boolean {
        if (FsPath.isVirtual(p) || trash.isInTrash(p)) return false
        return p.split('/', '!').any { it.length > 1 && it.startsWith('.') && it != ".." }
    }

    /**
     * Opening a path that goes through hidden folders (or selects a hidden file) turns hidden files on for
     * this session so the requested location is actually visible. The saved preference is left alone.
     */
    private fun revealHiddenFor(path: String, select: String?) {
        if (hidden) return
        if (hasHiddenSegment(path) || (select != null && hasHiddenSegment(select))) {
            _state.update { it.copy(showHidden = true) }
            toast(str(com.droid.wayfinder.R.string.toast_showing_hidden))
        }
    }

    private fun noteRecent(p: String) {
        if (FsPath.isVirtual(p) || trash.isInTrash(p)) return
        val norm = FsPath.normalize(p)
        _state.update { s -> s.copy(recentFolders = (listOf(p) + s.recentFolders.filter { it != p }).take(20)) }
        editIndex { index, roots ->
            if (!DirectoryIndex.isIndexablePath(norm) || !isWithinKnownRoots(norm, roots)) return@editIndex index
            val entry = IndexedDirectory(
                path = norm,
                name = FsPath.name(norm),
                isHidden = hasHiddenSegment(norm),
                depth = DirectoryIndex.depthRelativeToRoots(norm, roots),
                source = DirectorySource.RECENT,
            )
            index.withEntries(listOf(entry))
        }
    }

    fun back() = step { it.goBack() }
    fun forward() = step { it.goForward() }
    fun up() {
        val cur = tab.path
        val outerRoot = FsPath.zipSplit(cur)?.takeIf { it.second.isEmpty() }?.first ?: cur
        if (cur != FsPath.TRASH_ROOT && trash.isInTrash(cur)) {
            if (trash.isTopLevelItem(outerRoot) || !trash.isNestedItem(outerRoot)) {
                navigate(FsPath.TRASH_ROOT, select = outerRoot.takeIf { trash.isTopLevelItem(it) })
                return
            }
        }
        FsPath.parent(cur)?.let { parent ->
            val selectTarget = if (outerRoot != cur && FsPath.parent(outerRoot) == parent) outerRoot else cur
            navigate(parent, select = selectTarget)
        }
    }

    private fun step(f: (TabState) -> TabState) {
        val id = tab.id
        val from = tab.path
        updateTab(id, f)
        // Going back to an ancestor re-selects the folder we came from.
        load(id, select = from.takeIf { FsPath.parent(it) == tab.path }); persist(); revealInTree(tab.path)
    }

    fun open(entry: FileEntry, newTab: Boolean = false) {
        when {
            entry.isDir && newTab -> newTab(entry.path, activate = false)
            entry.isDir -> navigate(entry.path)
            isBrowsableArchive(entry) && newTab -> newTab(FsPath.zipRoot(entry.path), activate = false)
            isBrowsableArchive(entry) -> navigate(FsPath.zipRoot(entry.path))
            else -> openFile(entry.path, displayName = entry.name)
        }
    }

    /** Local archives (.zip, .tar.gz, .tgz, .tar) open as read-only folders (archives inside archives aren't supported). */
    fun isBrowsableArchive(e: FileEntry): Boolean {
        if (e.isDir || !FsPath.isLocalFile(e.path)) return false
        val n = e.name.lowercase()
        return n.endsWith(".zip") || n.endsWith(".tar.gz") || n.endsWith(".tgz") || n.endsWith(".tar")
    }

    fun isBrowsableZip(e: FileEntry) = isBrowsableArchive(e)

    /** "Browse archive": open the selected archive as a folder. */
    fun browseArchive(path: String) = navigate(FsPath.zipRoot(path))

    /** "Show in enclosing folder" for search results and collection items. */
    fun showInEnclosingFolder(path: String) {
        val outer = FsPath.zipSplit(path)?.takeIf { it.second.isEmpty() }?.first ?: path
        if (outer != FsPath.TRASH_ROOT && trash.isInTrash(outer)) {
            if (trash.isTopLevelItem(outer) || !trash.isNestedItem(outer)) {
                navigate(FsPath.TRASH_ROOT, select = outer.takeIf { trash.isTopLevelItem(it) })
                return
            }
        }
        val parent = FsPath.parent(path) ?: return
        revealHiddenFor(parent, path)
        navigate(parent, select = path)
    }

    /** Opens a terminal in [dir] (this folder by default). */
    /** True when "Open Terminal here" applies to the current folder and is switched on. */
    fun terminalHereAllowed(path: String = tab.path): Boolean =
        SharedUi.uiPrefs.value.openTerminalHere && FsPath.isLocalFile(path) && !FsPath.isVirtual(path) && !FsPath.isZip(path)

    fun openTerminalHere(dir: String = tab.path) {
        if (!FsPath.isLocalFile(dir)) return
        com.droid.wayfinder.platform.DesktopTerminal.open(dir) { toast(it) }
    }

    fun showOpenWith(path: String) {
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) { DesktopOpen.appsFor(path) }
            if (found.all.isEmpty() && found.apps.isEmpty()) toast("No application is registered for this file type")
            else showDialog(Dialog.OpenWith(path, found.apps, found.type, found.description, found.all))
        }
    }

    /** Replaced in tests, so they never write the user's real defaults. */
    internal var mimeDefaults = MimeDefaults()

    /** Opens [path] with [app]; with [setDefault], first makes it the default for [type]. */
    fun openWithApp(app: AppChoice, path: String, setDefault: Boolean = false, type: String = "", description: String = type) {
        dismissDialog()
        if (type.isNotEmpty()) settings.recentOpenWith = com.droid.wayfinder.data.recent.RecentApps.push(settings.recentOpenWith, type, app.id)
        val launchApp = { DesktopOpen.openWith(app, path) { toast(it) } }
        if (!setDefault) {
            launchApp()
            return
        }
        viewModelScope.launch {
            val defaults = mimeDefaults
            val (previous, saved) = withContext(Dispatchers.IO) { defaults.current(type) to defaults.set(type, app.id) }
            if (saved) {
                val undoable = previous != null && previous != app.id
                if (undoable) record(Undo.DefaultApp(type, restoreId = previous!!, otherId = app.id))
                toast(str(com.droid.wayfinder.R.string.open_with_default_set, app.name, description), undo = undoable)
            } else {
                val file = withContext(Dispatchers.IO) { defaults.overridingFile(type) }
                toast(
                    if (file != null) str(com.droid.wayfinder.R.string.open_with_default_overridden, file)
                    else str(com.droid.wayfinder.R.string.open_with_default_failed),
                )
            }
            launchApp()
        }
    }

    /** No app could open [path]: show it in Quick Look when that can preview it, otherwise report [message]. */
    fun onOpenFailed(path: String, message: String) {
        val t = tab
        val entry = t.visible(hidden).firstOrNull { it.path == path }
        if (entry == null || !hasQuickLookPreview(entry)) {
            toast(message)
            return
        }
        updateTab(t.id) { it.copy(selection = setOf(path), anchor = path, focused = path) }
        _state.update { it.copy(quickLook = path) }
        toast(str(com.droid.wayfinder.R.string.open_failed_previewing))
    }

    /** Files, and folders on this computer, can be opened with another application. */
    internal fun canOpenWith(e: FileEntry) = !e.isServer && !e.isShare && (!e.isDir || FsPath.isLocalFile(e.path))

    /** Applications found for a path, filled in the background so the "Open with" submenu can list them. */
    val openWithApps = androidx.compose.runtime.mutableStateMapOf<String, AppsForType>()

    fun prefetchOpenWith(path: String) {
        if (path in openWithApps || !FsPath.isLocalFile(path)) return
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) { DesktopOpen.appsFor(path) }
            if (openWithApps.size > 50) openWithApps.clear()
            openWithApps[path] = found
        }
    }

    /** Applications recently used for [type], newest first. */
    fun recentApps(type: String): List<String> = settings.recentOpenWith[type].orEmpty()

    /** "Open with…": always offers the app chooser. */
    fun openWith() {
        val e = tab.selectedEntries(hidden).singleOrNull()?.takeIf { canOpenWith(it) } ?: return
        openFile(e.path, chooser = true, displayName = e.name)
    }

    fun openSelection(newTab: Boolean = false) {
        val sel = tab.selectedEntries(hidden)
        if (sel.size == 1) open(sel.first(), newTab)
        else if (sel.isNotEmpty()) sel.filter { it.isDir }.forEach { open(it, newTab = true) }
        else {
            val fallback = tab.focused?.let { f -> tab.visible(hidden).firstOrNull { it.path == f } }
                ?: tab.visible(hidden).firstOrNull()
            if (fallback != null) open(fallback, newTab)
        }
    }

    private fun openFile(path: String, chooser: Boolean = false, displayName: String = FsPath.name(path)) {
        setCompactSidebarOpen(false)
        if (!chooser) Trace.count("open requested")
        if (FsPath.isLocalFile(path)) {
            emit(UiEvent.OpenFile(path, chooser))
            return
        }
        stageAndOpenFile(path, chooser, displayName)
    }

    private fun stageAndOpenFile(path: String, chooser: Boolean, displayName: String = FsPath.name(path)) {
        // Network files and archive entries are staged into the cache first so other apps can read them.
        val zip = FsPath.isZip(path)
        var stagedDir: File? = null
        var isEncryptedZipEntry = false
        launchOp(
            title = if (zip) "Extracting" else "Downloading",
            work = { report ->
                if (zip) {
                    isEncryptedZipEntry = repo.zip.hasEncryptedEntry(path)
                    if (repo.zip.needsPassword(path)) {
                        val split = FsPath.zipSplit(path)
                        throw ZipPasswordRequiredException(
                            archivePath = split?.first ?: path,
                            wrongPassword = false,
                            targetInnerPath = repo.zip.firstLockedInnerPath(path) ?: split?.second?.ifEmpty { null },
                        )
                    }
                }
                val subdir = when {
                    zip && isEncryptedZipEntry -> "zip-open/enc/$vmSessionId"
                    zip -> "zip-open"
                    else -> "remote-open"
                }
                val dir = File(AppDirs.cache, "$subdir/${cacheKeyFor(path)}").apply { mkdirs() }
                stagedDir = dir
                fileOps.transfer(listOf(path), dir.path, move = false, conflict = Conflict.Replace, onProgress = report)
            },
            onPasswordRequired = { e ->
                promptZipPassword(
                    archivePath = e.archivePath,
                    targetInnerPath = e.targetInnerPath,
                    error = zipPasswordErrorMessage(e),
                ) { stageAndOpenFile(path, chooser, displayName) }
            },
        ) { res ->
            val dir = stagedDir
            val fallbackName = FileInfo.sanitizeFileName(displayName.ifBlank { FsPath.name(path) }, "file")
            val staged = res.firstOrNull()?.target
                ?: dir?.let { File(it, fallbackName).path }
                ?: return@launchOp
            // Opaque provider IDs can stage without the real extension; restore it so
            // file-type detection works downstream.
            val wantedExt = fallbackName.substringAfterLast('.', "").lowercase()
            val target = if (wantedExt.isNotEmpty() && !staged.lowercase().endsWith(".$wantedExt")) {
                val renamed = File(File(staged).parentFile, fallbackName)
                if (File(staged).renameTo(renamed)) renamed.path else staged
            } else staged
            if (isEncryptedZipEntry && dir != null) {
                trackEncryptedStagedFile(dir)
            }
            emit(UiEvent.OpenFile(target, chooser))
        }
    }

    private fun cacheKeyFor(path: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(path.toByteArray(Charsets.UTF_8))
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }

    // ---------------------------------------------------------------- thumbnails for network / cloud files

    /** Bounds parallel downloads so scrolling a big SMB/NAS grid doesn't open dozens of streams at once. */
    private val thumbSlots = kotlinx.coroutines.sync.Semaphore(3)
    private val thumbLocks = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.sync.Mutex>()

    /** True if [e] can get an image/video thumbnail (local files, and network/cloud files such as SMB, NAS, WebDAV, FTP, cloud). */
    fun canThumbnail(e: FileEntry): Boolean {
        if (e.isDir || e.isLink || e.isServer || e.isShare) return false
        if (e.kind != FileKind.Image && e.kind != FileKind.Video) return false
        if (FsPath.isLocalFile(e.path)) {
            return e.mode == 0 || FileInfo.typeChar(e.mode) == '-'
        }
        if (!FsPath.isRemote(e.path) || FsPath.isZip(e.path)) return false
        return e.kind == FileKind.Video || e.size <= REMOTE_THUMB_MAX_IMAGE_BYTES
    }

    /**
     * Local file to decode a thumbnail/preview from. Local files are used after verifying they are regular
     * files; network and cloud files (SMB/NAS, WebDAV, FTP, OneDrive, Dropbox) are fetched
     * once into `cacheDir/thumbs` keyed by path, size and modification time. Large videos only fetch
     * their first [REMOTE_THUMB_VIDEO_PREFIX_BYTES], which is enough for a frame from most streamable files.
     * Returns null when no thumbnail can be produced.
     */
    suspend fun thumbnailSource(e: FileEntry): File? {
        if (!canThumbnail(e)) return null
        return withContext(Dispatchers.IO) {
            val frame = MediaThumbnails.cacheFile(e.path, e.size, e.modified)
            if (e.kind == FileKind.Video && frame.length() > 0) return@withContext frame
            if (FsPath.isLocalFile(e.path)) {
                val local = File(e.path).takeIf { FileInfo.isRegularFileNoFollow(e.path) } ?: return@withContext null
                return@withContext if (e.kind == FileKind.Video) MediaThumbnails.videoFrame(local, frame) else local
            }
            val ext = e.extension.lowercase().filter { it.isLetterOrDigit() }.take(8).ifEmpty { "bin" }
            val dir = File(AppDirs.cache, THUMBS_DIR)
            val target = File(dir, "${cacheKeyFor("${e.path}|${e.size}|${e.modified}")}.$ext")
            suspend fun decodable(fetched: File?) =
                if (fetched != null && e.kind == FileKind.Video) MediaThumbnails.videoFrame(fetched, frame) else fetched
            if (target.length() > 0) return@withContext decodable(target)
            val lock = thumbLocks.getOrPut(target.name) { kotlinx.coroutines.sync.Mutex() }
            val fetched = lock.withLock {
                if (target.length() > 0) return@withLock target
                thumbSlots.withPermit {
                    runCatching {
                        dir.mkdirs()
                        val limit = if (e.kind == FileKind.Video) REMOTE_THUMB_VIDEO_PREFIX_BYTES else REMOTE_THUMB_MAX_IMAGE_BYTES
                        val tmp = File(dir, "${target.name}.part")
                        try {
                            val canUseCloudThumb = e.kind == FileKind.Image &&
                                !com.droid.wayfinder.data.media.MediaPreviewSupport.isAnimatedImageExtension(e.extension)
                            val fetchedCloudThumb = canUseCloudThumb && (
                                (FsPath.isOneDrive(e.path) && onedrive.downloadThumbnailToFile(e.path, tmp)) ||
                                    (FsPath.isDropbox(e.path) && dropbox.downloadThumbnailToFile(e.path, tmp))
                                )
                            if (!fetchedCloudThumb) {
                                repo.fs(e.path).openInput(e.path).use { inp ->
                                    tmp.outputStream().use { out ->
                                        val buf = ByteArray(64 * 1024)
                                        var total = 0L
                                        while (total < limit) {
                                            currentCoroutineContext().ensureActive()
                                            val n = inp.read(buf, 0, minOf(buf.size.toLong(), limit - total).toInt())
                                            if (n < 0) break
                                            out.write(buf, 0, n)
                                            total += n
                                        }
                                    }
                                }
                            }
                            if (tmp.length() > 0 && tmp.renameTo(target)) target else null
                        } finally {
                            tmp.delete()
                        }
                    }.getOrNull()
                }
            }
            decodable(fetched)
        }
    }

    // ---------------------------------------------------------------- selection & focus

    fun click(path: String, ctrl: Boolean, shift: Boolean) =
        updateTab(tab.id) { it.clicked(path, ctrl, shift, hidden) }

    fun clearSelection(tabId: Long = tab.id) = updateTab(tabId) { it.copy(selection = emptySet()) }
    fun selectAll() = updateTab(tab.id) { it.selectAll(hidden) }
    fun invertSelection() = updateTab(tab.id) { it.invertSelection(hidden) }
    fun setSelection(paths: Set<String>, tabId: Long = tab.id) = updateTab(tabId) { t ->
        val orderedAnchor = when {
            paths.isEmpty() -> t.anchor
            t.anchor != null && t.anchor in paths -> t.anchor
            else -> t.visible(hidden).firstOrNull { it.path in paths }?.path ?: paths.first()
        }
        t.copy(selection = paths, anchor = orderedAnchor)
    }

    /** Moves keyboard roving focus into the visible portion of [TabState.selection] after a marquee drag finishes. */
    fun syncFocusToSelection(tabId: Long = tab.id, preferVisible: List<String> = emptyList()) = updateTab(tabId) { t ->
        if (t.selection.isEmpty()) return@updateTab t
        val curFocused = t.focused
        if (curFocused != null && curFocused in t.selection && (preferVisible.isEmpty() || curFocused in preferVisible)) {
            return@updateTab t
        }
        val nextFocus = preferVisible.lastOrNull { it in t.selection }
            ?: t.anchor?.takeIf { it in t.selection }
            ?: t.visible(hidden).firstOrNull { it.path in t.selection }?.path
        t.copy(focused = nextFocus)
    }
    fun setSelectionIfNotSelected(path: String) { if (path !in tab.selection) updateTab(tab.id) { it.copy(selection = setOf(path), anchor = path, focused = path) } }

    fun moveFocus(delta: Int, extend: Boolean = false, keepSelection: Boolean = false) =
        updateTab(tab.id) { it.moveFocus(delta, extend, keepSelection, hidden) }

    fun focusEdge(last: Boolean, extend: Boolean) =
        updateTab(tab.id) { it.moveFocus(if (last) Int.MAX_VALUE / 2 else -Int.MAX_VALUE / 2, extend, false, hidden) }

    fun typeAhead(prefix: String) {
        val t = tab
        val path = typeAheadMatch(t.visible(hidden).map { it.path to it.name }, t.focused, prefix, SharedUi.uiPrefs.value.typeAheadCycle) ?: return
        updateTab(t.id) { it.copy(selection = setOf(path), anchor = path, focused = path) }
    }

    fun toggleFocusedSelection() {
        val f = tab.focused ?: return
        updateTab(tab.id) { it.copy(selection = if (f in it.selection) it.selection - f else it.selection + f, anchor = f) }
    }

    // ---------------------------------------------------------------- quick look (Space)

    fun toggleQuickLook() {
        if (_state.value.quickLook != null) { closeQuickLook(); return }
        val t = tab
        val target = t.focused?.takeIf { it in t.selection }
            ?: t.selectedEntries(hidden).firstOrNull()?.path
            ?: t.focused
            ?: t.visible(hidden).firstOrNull()?.path
            ?: return
        if (target !in t.selection) updateTab(t.id) { it.copy(selection = setOf(target), anchor = target, focused = target) }
        _state.update { it.copy(quickLook = target) }
    }

    fun closeQuickLook() { if (_state.value.quickLook != null) _state.update { it.copy(quickLook = null) } }

    /** Moves to the previous/next item while Quick Look stays open. */
    fun quickLookMove(delta: Int) {
        val t = tab
        val cur = _state.value.quickLook ?: return
        if (t.focused != cur) updateTab(t.id) { it.copy(focused = cur, anchor = cur, selection = setOf(cur)) }
        moveFocus(delta)
        tab.focused?.let { f -> _state.update { it.copy(quickLook = f) } }
    }

    // ---------------------------------------------------------------- view options

    fun setViewMode(m: ViewMode) {
        settings.viewMode = m
        val s = _state.value
        val t = tab
        if (m == ViewMode.Details && !s.isColumnVisible(t.sortKey) && settings.sortKey == t.sortKey) {
            settings.sortKey = SortKey.Name
            settings.sortAsc = true
        }
        updateTab(t.id) { cur ->
            if (m == ViewMode.Details && !s.isColumnVisible(cur.sortKey)) {
                cur.copy(viewMode = m, sortKey = SortKey.Name, sortAsc = true)
            } else {
                cur.copy(viewMode = m)
            }
        }
    }

    fun setSort(key: SortKey, asc: Boolean? = null) {
        val t = tab
        val a = asc ?: if (t.sortKey == key) !t.sortAsc else true
        settings.sortKey = key; settings.sortAsc = a
        updateTab(t.id) { it.copy(sortKey = key, sortAsc = a) }
    }

    fun toggleHidden() {
        val next = !hidden
        settings.showHidden = next
        val now = System.currentTimeMillis()
        _state.update { s ->
            val tabs = s.tabs.map { if (next) it else pruneTabToVisible(it, next, if (it.recentsNowMs != 0L) it.recentsNowMs else now) }
            val sec = s.secondary?.let { if (next) it else pruneTabToVisible(it, next, if (it.recentsNowMs != 0L) it.recentsNowMs else now) }
            val activeAfter = (if (s.rightActive && s.dualPane) sec else null)
                ?: tabs.firstOrNull { it.id == s.activeId }
                ?: tabs.first()
            val visibleActive = activeAfter.visible(next, if (activeAfter.recentsNowMs != 0L) activeAfter.recentsNowMs else now).mapTo(HashSet()) { it.path }
            s.copy(
                showHidden = next,
                tabs = tabs,
                secondary = sec,
                quickLook = s.quickLook?.takeIf { it in visibleActive },
            )
        }
    }
    fun toggleSidebar() { settings.sidebarVisible = !_state.value.sidebarVisible; _state.update { it.copy(sidebarVisible = !it.sidebarVisible) } }
    fun setCompactSidebarOpen(open: Boolean) {
        if (_state.value.compactSidebarOpen != open) {
            _state.update { it.copy(compactSidebarOpen = open) }
        }
    }
    fun toggleCompactSidebar() = setCompactSidebarOpen(!_state.value.compactSidebarOpen)
    fun togglePreview() { settings.previewVisible = !_state.value.previewVisible; _state.update { it.copy(previewVisible = !it.previewVisible) } }
    // The two sizes a resize changes on every step are kept out of AppState, which recomposes most of the UI.
    /** The sidebar's width in dp. Read it in layout or in handlers, so a drag doesn't recompose. */
    val sidebarWidth: Float get() = liveSidebarWidth
    private var liveSidebarWidth by mutableFloatStateOf(settings.sidebarWidth)
    fun setSidebarWidth(w: Float) { settings.sidebarWidth = w; liveSidebarWidth = w }
    fun setGridSize(s: Float) { val v = s.coerceIn(80f, 280f); settings.gridSize = v; _state.update { it.copy(gridSize = v) } }
    /** Columns and rows on screen, for arrow keys and Page Up/Down. Plain fields: nothing drawn depends on them. */
    var gridColumns = 1; private set
    var pageSize = 10; private set
    fun setGridColumns(c: Int, page: Int) { gridColumns = c; pageSize = page }
    private fun cancelAddressAutocomplete() {
        addressSegmentGen.incrementAndGet()
        addressSegmentJob?.cancel()
        addressSegmentJob = null
        activeAddressSegmentParent = null
        liveListedParents.clear()
    }

    fun setAddressEditing(on: Boolean) {
        val wasEditing = _state.value.addressEditing
        if (!on) {
            cancelAddressAutocomplete()
        }
        _state.update { it.copy(addressEditing = on, addressTabCompletable = if (on) it.addressTabCompletable else false) }
        if (on && !wasEditing) refreshDirectoryIndex(force = false)
    }
    fun setAddressTabCompletable(completable: Boolean) {
        if (_state.value.addressTabCompletable != completable) {
            _state.update { it.copy(addressTabCompletable = completable) }
        }
    }
    fun setTextFocus(on: Boolean) { if (_state.value.textFocus != on) _state.update { it.copy(textFocus = on) } }
    fun requestSearchFocus() = _state.update { it.copy(focusSearch = it.focusSearch + 1) }
    fun showDialog(d: Dialog?) {
        if (d !is Dialog.Properties) {
            hashJob?.cancel(); hashJob = null
            mediaJob?.cancel(); mediaJob = null
            imageJob?.cancel(); imageJob = null
        }
        val cur = _state.value.dialog
        if (d != null && d !is Dialog.Settings && cur is Dialog.Settings) {
            returnToSettingsSection = cur.initialSection
        } else if (d == null || d is Dialog.Settings) {
            returnToSettingsSection = null
        }
        if (d !is Dialog.ZipPassword) {
            zipVerifyJob?.cancel(); zipVerifyJob = null
            val onCancel = pendingZipCancel
            pendingZipAction = null
            pendingZipCancel = null
            pendingZipRemoteStamp = null
            onCancel?.invoke()
        }
        if (d != null) cancelAddressAutocomplete()
        _state.update {
            it.copy(
                dialog = d,
                compactSidebarOpen = if (d != null) false else it.compactSidebarOpen,
                addressEditing = if (d != null) false else it.addressEditing,
                addressTabCompletable = if (d != null) false else it.addressTabCompletable,
            )
        }
    }

    fun dismissDialog() {
        val cur = _state.value.dialog
        if (cur is Dialog.Settings) {
            returnToSettingsSection = null
            showDialog(null)
        } else {
            val back = returnToSettingsSection
            returnToSettingsSection = null
            showDialog(back?.let { Dialog.Settings(it) })
        }
    }

    fun showSettings(section: SettingsSection = SettingsSection.Integrations) {
        returnToSettingsSection = null
        showDialog(Dialog.Settings(section))
    }

    fun updateSettingsSection(section: SettingsSection) {
        if (_state.value.dialog is Dialog.Settings) {
            _state.update { it.copy(dialog = Dialog.Settings(section)) }
        }
    }

    fun closeSettings() {
        returnToSettingsSection = null
        showDialog(null)
    }

    // ── Benchmark (Settings → System & About) ─────────────────────────────

    /** Starts the benchmark; BenchmarkHost in AppRoot runs it, because it needs the window's frame clock. */
    fun startBenchmark() {
        if (_state.value.benchmark != null) return
        closeSettings()
        _state.update { it.copy(benchmark = BenchmarkProgress(0, STEPS, "Starting")) }
    }

    fun updateBenchmark(progress: BenchmarkProgress) = _state.update { if (it.benchmark != null) it.copy(benchmark = progress) else it }

    fun finishBenchmark(report: com.droid.wayfinder.data.benchmark.BenchmarkReport) {
        _state.update { it.copy(benchmark = null) }
        showDialog(Dialog.BenchmarkResult(report))
    }

    /** Stops a running benchmark: BenchmarkHost's effect ends, and the runner puts the tab and view mode back. */
    fun cancelBenchmark() = _state.update { it.copy(benchmark = null) }

    fun showToast(message: String) = toast(message)

    fun sidebarModuleTitle(module: SidebarModule): String = when (module) {
        SidebarModule.OneDrive -> str(com.droid.wayfinder.R.string.onedrive_section)
        SidebarModule.Dropbox -> str(com.droid.wayfinder.R.string.dropbox_section)
        SidebarModule.NetworkAndCloud -> str(com.droid.wayfinder.R.string.network_and_cloud_section)
        SidebarModule.ColorTags -> str(com.droid.wayfinder.R.string.color_tags_section)
    }

    private fun onSidebarVisibilityUpdated(vis: SidebarVisibility) {
        val prev = _state.value.sidebarVisibility
        if (prev != vis) {
            _state.update { it.copy(sidebarVisibility = vis) }
        }
        if (!vis.networkAndCloud) discovery.stop()
    }

    fun setSidebarModuleVisible(module: SidebarModule, visible: Boolean, withUndoToast: Boolean = false) {
        val prev = _state.value.sidebarVisibility.isVisible(module)
        if (prev == visible) return
        val next = SharedUi.setSidebarModuleVisible(module, visible)
        onSidebarVisibilityUpdated(next)
        if (withUndoToast && !visible) {
            record(Undo.SidebarModuleToggle(module, previousVisible = true))
            toast(
                msg = str(com.droid.wayfinder.R.string.toast_sidebar_section_hidden, sidebarModuleTitle(module)),
                undo = true,
            )
        }
    }

    fun hideSidebarModuleWithUndo(module: SidebarModule) =
        setSidebarModuleVisible(module, visible = false, withUndoToast = true)

    private fun zipPasswordErrorMessage(e: ZipPasswordRequiredException): String? =
        if (e.wrongPassword && !e.fromArchiveFallback) {
            str(com.droid.wayfinder.R.string.dialog_zip_password_incorrect)
        } else {
            null
        }

    private fun promptZipPassword(
        archivePath: String,
        targetInnerPath: String? = null,
        remoteStamp: Long? = null,
        error: String? = null,
        onCancel: (() -> Unit)? = null,
        retry: () -> Unit,
    ) {
        pendingZipAction = retry
        pendingZipCancel = onCancel
        pendingZipRemoteStamp = remoteStamp
        showDialog(
            Dialog.ZipPassword(
                archivePath = archivePath,
                archiveName = FsPath.name(archivePath),
                error = error,
                targetInnerPath = targetInnerPath,
            ),
        )
    }

    fun submitZipPassword(archivePath: String, password: String) {
        val cur = _state.value.dialog as? Dialog.ZipPassword ?: return
        if (cur.archivePath != archivePath || cur.verifying || password.isEmpty()) return
        val targetInner = cur.targetInnerPath
        val remoteStamp = pendingZipRemoteStamp
        _state.update { s ->
            val d = s.dialog as? Dialog.ZipPassword
            if (d?.archivePath == archivePath) s.copy(dialog = d.copy(verifying = true, error = null)) else s
        }
        zipVerifyJob?.cancel()
        zipVerifyJob = viewModelScope.launch {
            var resolvedInner: String? = targetInner
            try {
                withContext(Dispatchers.IO) {
                    val verifyFile = if (FsPath.isLocal(archivePath) && File(archivePath).isFile) {
                        File(archivePath)
                    } else {
                        // Stage remote encrypted archive once under cacheDir/zip-stage/<vmSessionId>/ and reuse across retries.
                        val existing = stagedRemoteZip?.takeIf { it.first == archivePath && it.second.isFile }?.second
                        existing ?: fileOps.stageRemoteArchive(archivePath).also { staged ->
                            clearStagedRemoteZip()
                            stagedRemoteZip = archivePath to staged
                        }
                    }
                    if (resolvedInner == null) {
                        resolvedInner = ZipCrypto.firstEncryptedInnerPath(verifyFile) { inner ->
                            repo.zip.passwordFor(archivePath, innerPath = inner, remoteStamp = remoteStamp) == null
                        }
                    }
                    ZipCrypto.verifyPassword(verifyFile, archivePath, password, targetInnerPath = resolvedInner)
                }
                if ((_state.value.dialog as? Dialog.ZipPassword)?.archivePath != archivePath) return@launch
                repo.zip.setPassword(archivePath, password, innerPath = resolvedInner, remoteStamp = remoteStamp)
                val action = pendingZipAction
                pendingZipAction = null
                pendingZipCancel = null
                pendingZipRemoteStamp = null
                dismissDialog()
                action?.invoke()
            } catch (e: CancellationException) {
                throw e
            } catch (_: ZipPasswordRequiredException) {
                _state.update { s ->
                    val d = s.dialog as? Dialog.ZipPassword
                    if (d?.archivePath == archivePath) {
                        s.copy(
                            dialog = d.copy(
                                verifying = false,
                                targetInnerPath = d.targetInnerPath ?: resolvedInner,
                                error = str(com.droid.wayfinder.R.string.dialog_zip_password_incorrect),
                            ),
                        )
                    } else s
                }
            } catch (e: Throwable) {
                clearStagedRemoteZip()
                dismissDialog()
                toast(e.message ?: "Couldn't unlock archive")
            }
        }
    }

    // ---------------------------------------------------------------- zoom, theme, columns, windows

    /** Ctrl+= / Ctrl+- in 10% steps; [steps] = 0 resets to 100%. Range 70%–160%. */
    fun zoomBy(steps: Int) {
        val z = if (steps == 0) 1f else (((_state.value.zoom * 10).roundToInt() + steps).coerceIn(7, 16)) / 10f
        settings.zoom = z
        _state.update { it.copy(zoom = z) }
        toast(
            msg = str(com.droid.wayfinder.R.string.toast_zoom_percent, (z * 100).roundToInt()),
            key = "zoom",
            durationMs = EPHEMERAL_TOAST_DURATION_MS,
        )
    }

    fun setZoom(zoomFactor: Float) {
        val z = ((zoomFactor * 20f).roundToInt().coerceIn(14, 32)) / 20f
        settings.zoom = z
        _state.update { it.copy(zoom = z) }
    }

    fun setThemeMode(mode: ThemeMode) {
        if (_state.value.theme == mode) return
        SharedUi.setTheme(mode)
        toast(
            msg = str(com.droid.wayfinder.R.string.toast_theme_changed, mode.label),
            key = "theme",
            durationMs = EPHEMERAL_TOAST_DURATION_MS,
        )
    }

    /** System → Light → Dark → System. */
    fun cycleTheme() {
        val next = ThemeMode.entries[(_state.value.theme.ordinal + 1) % ThemeMode.entries.size]
        SharedUi.setTheme(next)
        toast(
            msg = str(com.droid.wayfinder.R.string.toast_theme_changed, next.label),
            key = "theme",
            durationMs = EPHEMERAL_TOAST_DURATION_MS,
        )
    }

    private fun AppState.resetSortForHiddenColumns(): AppState = copy(
        tabs = tabs.map { t -> if (!isColumnVisible(t.sortKey)) t.copy(sortKey = SortKey.Name, sortAsc = true) else t },
        secondary = secondary?.let { t -> if (!isColumnVisible(t.sortKey)) t.copy(sortKey = SortKey.Name, sortAsc = true) else t },
    )

    fun setColumnVisible(key: SortKey, visible: Boolean) {
        if (key == SortKey.Name) return
        settings.setColumnVisible(key, visible)
        if (!visible && settings.sortKey == key) {
            settings.sortKey = SortKey.Name
            settings.sortAsc = true
        }
        _state.update { s ->
            val updated = when (key) {
                SortKey.Name -> s
                SortKey.Modified -> s.copy(modifiedColumn = visible)
                SortKey.Type -> s.copy(typeColumn = visible)
                SortKey.Size -> s.copy(sizeColumn = visible)
                SortKey.Tags -> s.copy(tagsColumn = visible)
                SortKey.Permissions -> s.copy(permsColumn = visible)
            }
            if (visible) updated else updated.resetSortForHiddenColumns()
        }
    }

    fun toggleColumn(key: SortKey) {
        if (key == SortKey.Name) return
        setColumnVisible(key, !_state.value.isColumnVisible(key))
    }

    fun toggleModifiedColumn() = toggleColumn(SortKey.Modified)
    fun toggleTypeColumn() = toggleColumn(SortKey.Type)
    fun toggleSizeColumn() = toggleColumn(SortKey.Size)
    fun toggleTagsColumn() = toggleColumn(SortKey.Tags)
    fun togglePermsColumn() = toggleColumn(SortKey.Permissions)

    fun setColumnWidth(key: SortKey, widthDp: Float) {
        if (key == SortKey.Name) return
        setColumnWidths(mapOf(key to widthDp))
    }

    fun setColumnWidths(updates: Map<SortKey, Float>) {
        val clamped = updates.filterKeys { it != SortKey.Name }.mapValues { (_, w) ->
            w.coerceIn(com.droid.wayfinder.data.browse.MIN_COLUMN_WIDTH_DP, com.droid.wayfinder.data.browse.MAX_COLUMN_WIDTH_DP)
        }
        if (clamped.isEmpty()) return
        val next = _state.value.columnWidths + clamped
        settings.columnWidths = next
        _state.update { s -> s.copy(columnWidths = s.columnWidths + clamped) }
    }

    fun resetColumnWidth(key: SortKey) {
        if (key == SortKey.Name) return
        setColumnWidth(key, com.droid.wayfinder.data.browse.defaultColumnWidth(key))
    }

    fun resetColumnWidths(vararg keys: SortKey) {
        val updates = keys.filter { it != SortKey.Name }
            .associateWith { com.droid.wayfinder.data.browse.defaultColumnWidth(it) }
        setColumnWidths(updates)
    }

    /** Width in dp of the active Details-view pane (null when there is none) and its font scale. */
    private var detailsWidthDp by mutableStateOf<Float?>(null)
    private var detailsFontScale by mutableFloatStateOf(1f)

    fun setActiveDetailsViewport(widthDp: Float?, fontScale: Float = 1f) {
        detailsWidthDp = widthDp
        detailsFontScale = fontScale
    }

    /** The metadata columns the active pane shows, which scopes the column-move actions. */
    fun displayedMetadataColumns(s: AppState = _state.value): List<SortKey> =
        detailsWidthDp?.let { visibleColumnsForWidthDp(s, it, detailsFontScale) } ?: s.visibleMetadataColumns

    fun moveColumn(key: SortKey, delta: Int, scope: List<SortKey>? = null) {
        if (key == SortKey.Name || delta == 0) return
        val s = _state.value
        val order = com.droid.wayfinder.data.settings.normalizeColumnOrder(s.columnOrder).toMutableList()
        val visible = scope ?: displayedMetadataColumns(s)
        val visIdx = visible.indexOf(key)
        val fromIdx = order.indexOf(key)
        if (fromIdx < 0 || visIdx < 0) return
        val targetVisIdx = visIdx + delta
        if (targetVisIdx !in visible.indices) return
        val targetIdx = order.indexOf(visible[targetVisIdx])
        if (targetIdx < 0 || targetIdx == fromIdx) return
        order.add(targetIdx, order.removeAt(fromIdx))
        settings.columnOrder = order
        _state.update { it.copy(columnOrder = order) }
    }

    fun setColumnOrder(order: List<SortKey>) {
        val normalized = com.droid.wayfinder.data.settings.normalizeColumnOrder(order)
        settings.columnOrder = normalized
        _state.update { it.copy(columnOrder = normalized) }
    }

    fun resetColumns() {
        settings.resetColumns()
        if (!settings.isColumnVisible(settings.sortKey)) {
            settings.sortKey = SortKey.Name
            settings.sortAsc = true
        }
        _state.update { s ->
            s.copy(
                modifiedColumn = true,
                typeColumn = true,
                sizeColumn = true,
                tagsColumn = false,
                permsColumn = false,
                columnOrder = com.droid.wayfinder.data.browse.DEFAULT_METADATA_COLUMNS,
                columnWidths = com.droid.wayfinder.data.browse.DEFAULT_COLUMN_WIDTHS,
            ).resetSortForHiddenColumns()
        }
    }

    fun toggleStatusBar() {
        val next = !_state.value.statusBarVisible
        settings.statusBarVisible = next
        _state.update { it.copy(statusBarVisible = next) }
    }

    /** Ctrl+N / "Open in new window". */
    fun newWindow(path: String? = null) = emit(UiEvent.NewWindow(path))

    // ---------------------------------------------------------------- stars & color tags

    private fun markTargets(): List<String> = selectionPaths().filter { !FsPath.isVirtual(it) && !trash.isInTrash(it) }.ifEmpty {
        listOf(tab.path).filter { !FsPath.isVirtual(it) && !trash.isInTrash(it) }
    }

    /** Stars (or unstars, if all are starred) the selection — the current folder when nothing is selected. */
    fun toggleStar(paths: List<String> = markTargets()) {
        val valid = paths.filter { !FsPath.isVirtual(it) && !trash.isInTrash(it) }
        if (valid.isEmpty()) return
        val starring = !valid.all { _state.value.marks.isStarred(it) }
        SharedUi.updateMarks { it.toggleStar(valid) }
        toast(if (starring) str(com.droid.wayfinder.R.string.toast_added_to_starred) else str(com.droid.wayfinder.R.string.toast_removed_from_starred))
    }

    fun toggleTag(tag: ColorTag, paths: List<String> = markTargets()) {
        val valid = paths.filter { !FsPath.isVirtual(it) && !trash.isInTrash(it) }
        if (valid.isNotEmpty()) SharedUi.updateMarks { it.toggleTag(valid, tag) }
    }

    private fun remapMarks(pairs: List<Pair<String, String>>) {
        if (pairs.isEmpty()) return
        SharedUi.updateMarks { m -> pairs.fold(m) { acc, (a, b) -> acc.renamed(a, b) } }
        editIndex { index, roots -> pairs.fold(index) { idx, (from, to) -> idx.renamed(from, to, roots) } }
        val curPins = currentPins()
        if (curPins.isNotEmpty()) {
            val updatedPins = pairs.fold(curPins) { pins, (from, to) ->
                if (from == to) pins
                else pins.map { p ->
                    when {
                        p == from -> to
                        p.startsWith("$from/") -> to + p.substring(from.length)
                        else -> p
                    }
                }.distinct()
            }
            if (updatedPins != curPins) setPins(updatedPins)
        }
    }

    fun openPalette() {
        cancelAddressAutocomplete()
        _state.update { it.copy(paletteOpen = true, quickLook = null, addressEditing = false, addressTabCompletable = false) }
    }
    fun closePalette() = _state.update { it.copy(paletteOpen = false, textFocus = false) }

    // ---------------------------------------------------------------- Miller columns

    /** Listing of an ancestor column (current folder uses the tab's own entries). Errors yield an empty list. */
    suspend fun listForColumn(path: String): List<FileEntry> = withContext(Dispatchers.IO) {
        try { listAny(path) } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
    }

    /** Click in an ancestor column: folders become the current folder, files are revealed in their folder. */
    fun columnClick(entry: FileEntry) {
        if (entry.isDir) navigate(entry.path)
        else FsPath.parent(entry.path)?.let { navigate(it, select = entry.path) }
    }

    /** → in columns view: enter the focused/selected folder. */
    fun columnEnter() {
        val t = tab
        val e = t.focused?.let { f -> t.visible(hidden).firstOrNull { it.path == f } } ?: t.selectedEntries(hidden).singleOrNull() ?: return
        if (e.isDir) navigate(e.path)
    }

    // ---------------------------------------------------------------- search

    private fun pruneTabToVisible(cur: TabState, showHidden: Boolean, nowMs: Long): TabState {
        val visiblePaths = cur.visible(showHidden, nowMs).mapTo(HashSet()) { it.path }
        return cur.copy(
            selection = cur.selection.filterTo(HashSet()) { it in visiblePaths },
            focused = cur.focused?.takeIf { it in visiblePaths },
            anchor = cur.anchor?.takeIf { it in visiblePaths },
        )
    }

    private fun updateTabPruningVisible(tabId: Long, transform: (TabState, Long) -> TabState) {
        val now = System.currentTimeMillis()
        _state.update { s ->
            var nextQuickLook = s.quickLook
            fun applyTo(cur: TabState): TabState {
                val updated = transform(cur, now)
                val effNow = if (updated.recentsNowMs != 0L) updated.recentsNowMs else now
                val pruned = pruneTabToVisible(updated, s.showHidden, effNow)
                if (cur.id == s.active.id && nextQuickLook != null) {
                    val visiblePaths = pruned.visible(s.showHidden, effNow).mapTo(HashSet()) { it.path }
                    if (nextQuickLook !in visiblePaths) nextQuickLook = null
                }
                return pruned
            }
            s.copy(
                tabs = s.tabs.map { if (it.id == tabId) applyTo(it) else it },
                secondary = s.secondary?.let { if (it.id == tabId) applyTo(it) else it },
                quickLook = nextQuickLook,
            )
        }
    }

    /** Changes the search scope/category/date filters and re-runs the current search. */
    fun setSearchFilter(f: SearchFilter) {
        updateTab(tab.id) { it.copy(searchFilter = f) }
        setQuery(tab.query)
    }

    /** Updates the category / date filter in the Recents view, pruning selection and Quick Look to items that remain visible. */
    fun setRecentsFilter(f: RecentsFilter, tabId: Long = tab.id) {
        updateTabPruningVisible(tabId) { cur, now ->
            cur.copy(recentsFilter = f, recentsNowMs = now)
        }
    }

    fun setQuery(q: String) {
        searchJob?.cancel()
        val id = tab.id
        searchTabId = id
        val root = tab.path
        val filter = tab.searchFilter
        // "Everywhere" walks every storage volume; "This folder" walks the current folder (not virtual views).
        val starts = when {
            filter.scope == SearchScope.Everywhere -> roots().map { it.path }.filter { it != "/" } // never walk "/"
            FsPath.isVirtual(root) -> emptyList()
            else -> listOf(root)
        }
        if (q.isBlank() || starts.isEmpty()) {
            searchTabId = -1L
            updateTabPruningVisible(id) { cur, now ->
                cur.copy(
                    query = q,
                    searching = false,
                    searchResults = if (q.isBlank()) null else emptyList(),
                    recentsNowMs = if (cur.path == FsPath.RECENTS_ROOT) now else cur.recentsNowMs,
                )
            }
            return
        }
        updateTab(id) { it.copy(query = q, searchResults = it.searchResults ?: emptyList(), searching = true) }
        val needle = foldForSearch(q.trim())
        val now = System.currentTimeMillis()
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            val found = ArrayList<FileEntry>()
            val queue = ArrayDeque<String>().apply { addAll(starts) }
            val seen = HashSet<String>().apply { addAll(starts) }
            var dirs = 0
            var lastPush = 0L
            try {
                while (queue.isNotEmpty() && found.size < 5000 && dirs < 200_000 && isActive) {
                    val dir = queue.removeFirst()
                    dirs++
                    val list = try { repo.fs(dir).list(dir) } catch (_: Exception) { continue }
                    for (e in list) {
                        // Linked folders are not followed (symlink loops would make the walk endless).
                        if (e.isDir && !e.isLink && (hidden || !e.isHidden) && seen.add(e.path)) queue.add(e.path)
                        if (matchesSearchQuery(e, needle) && filter.matches(e, now)) found += e
                    }
                    val tick = System.currentTimeMillis()
                    if (tick - lastPush > 150) {
                        lastPush = tick
                        val snapshot = found.toList()
                        updateTab(id) { if (it.query == q) it.copy(searchResults = snapshot) else it }
                    }
                }
            } finally {
                val snapshot = found.toList()
                updateTabPruningVisible(id) { cur, _ ->
                    if (cur.query == q) cur.copy(searchResults = snapshot, searching = false) else cur
                }
            }
        }
    }

    // ---------------------------------------------------------------- tree & pins

    fun toggleTree(path: String) {
        if (path in _tree.value.expanded) {
            _tree.update { it.copy(expanded = it.expanded - path) }
        } else {
            _tree.update { it.copy(expanded = it.expanded + path) }
            ensureChildren(path)
        }
    }

    /** Drops [root] and everything below it from the sidebar tree. */
    private fun pruneTree(root: String) = _tree.update { t ->
        t.copy(
            children = t.children.filterKeys { !FsPath.isWithin(root, it) },
            expanded = t.expanded.filterTo(HashSet()) { !FsPath.isWithin(root, it) },
        )
    }

    private fun expandTree(path: String) {
        _tree.update { it.copy(expanded = it.expanded + path) }
        ensureChildren(path)
    }

    private fun ensureChildren(path: String, force: Boolean = false) {
        val t = _tree.value
        if ((!force && path in t.children) || path in t.loading) return
        _tree.update { it.copy(loading = it.loading + path) }
        viewModelScope.launch {
            try {
                val dirs = withContext(Dispatchers.IO) {
                    repo.list(path).filter { it.isDir && !it.isLink }.sortedWith { a, b -> naturalCompare(a.name, b.name) }
                }
                val knownRoots = allKnownRootPaths()
                if (!isWithinKnownRoots(path, knownRoots)) {
                    _tree.update { it.copy(expanded = it.expanded - path, loading = it.loading - path) }
                } else {
                    _tree.update { it.copy(children = it.children + (path to dirs), loading = it.loading - path) }
                    editIndex { index, roots -> if (isWithinKnownRoots(path, roots)) index.withChildDirectories(path, dirs, roots) else index }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: RemoteAuthException) {
                _tree.update { it.copy(expanded = it.expanded - path, loading = it.loading - path) }
                promptAuth(e.host)
            } catch (e: Exception) {
                val known = isWithinKnownRoots(path, allKnownRootPaths())
                _tree.update {
                    if (known) it.copy(children = it.children + (path to emptyList()), loading = it.loading - path)
                    else it.copy(expanded = it.expanded - path, loading = it.loading - path)
                }
            }
        }
    }

    /** Alt+Shift+L: expand the tree down to the current folder and scroll the sidebar to it. */
    fun locateInTree() {
        if (!_state.value.sidebarVisible) toggleSidebar()
        revealInTree(tab.path)
        _state.update { it.copy(treeLocate = it.treeLocate + 1) }
    }

    fun collapseTree() = _tree.update { it.copy(expanded = emptySet()) }

    private fun revealInTree(p: String) {
        // Inside an archive, reveal the folder that contains the .zip.
        val path = FsPath.zipSplit(p)?.first ?: p
        if (FsPath.isVirtual(path) || trash.isInTrash(path)) return
        // Stop at the sidebar roots so we never list (and maybe prompt for) folders above a mount's base path.
        val rootPaths = _state.value.roots.map { it.path } +
            _state.value.network.map { it.path } +
            _state.value.mounts.map { it.path } +
            _state.value.oneDriveAccounts.map { it.rootPath } +
            _state.value.dropboxAccounts.map { it.rootPath }
        // A root is already visible: don't expand the roots that contain it.
        if (path in rootPaths || rootPaths.none { FsPath.isWithin(it, path) }) return
        var cur = FsPath.parent(path)
        while (cur != null && cur != FsPath.SMB_ROOT) {
            if (cur !in _tree.value.expanded) expandTree(cur) else ensureChildren(cur)
            if (cur in rootPaths) break
            cur = FsPath.parent(cur)
        }
    }

    private fun currentPins(): List<String> = settings.pins ?: _state.value.pins

    fun togglePin(path: String) { if (path in currentPins()) unpin(path) else pin(path) }

    /** Pins all [paths] unless every one is already pinned, in which case they are all unpinned. */
    fun togglePins(paths: List<String> = markTargets()) {
        val valid = paths.filter { !FsPath.isVirtual(it) && !trash.isInTrash(it) }
        if (valid.isEmpty()) return
        if (valid.any { FsPath.isZip(it) }) { toast(str(com.droid.wayfinder.R.string.toast_archive_pin_unsupported)); return }
        val cur = currentPins()
        if (valid.all { it in cur }) {
            val next = cur.filter { it !in valid.toSet() }
            setPins(next)
            toast(if (valid.size == 1) str(com.droid.wayfinder.R.string.toast_unpinned_single, FsPath.name(valid[0])) else icuStr(com.droid.wayfinder.R.string.toast_unpinned_many_plural, valid.size))
        } else {
            val added = valid.filter { it !in cur }
            setPins(cur + added)
            toast(if (added.size == 1) str(com.droid.wayfinder.R.string.toast_pinned_single, FsPath.name(added[0])) else icuStr(com.droid.wayfinder.R.string.toast_pinned_many_plural, added.size))
        }
    }

    fun pin(path: String) {
        val cur = currentPins()
        if (path in cur || FsPath.isVirtual(path) || trash.isInTrash(path)) return
        if (FsPath.isZip(path)) { toast("Folders inside archives can't be pinned"); return }
        setPins(cur + path)
        toast(str(com.droid.wayfinder.R.string.toast_pinned_single, FsPath.name(path)))
    }

    fun unpin(path: String) {
        val cur = currentPins()
        if (path !in cur) return
        setPins(cur - path)
        toast("Unpinned ${FsPath.name(path)}")
    }

    /** Opens a pinned folder or file from the sidebar (navigates into folders/archives, opens and reveals regular files). */
    fun openPinned(path: String, newTab: Boolean = false) {
        pendingPinOpens.incrementAndGet()
        viewModelScope.launch {
            try {
                if (FsPath.isLocalFile(path)) {
                    val localEntry = withContext(Dispatchers.IO) {
                        val f = File(path)
                        if (f.isFile) FileEntry(path = path, name = f.name, isDir = false, size = f.length(), modified = f.lastModified()) else null
                    }
                    if (localEntry != null) {
                        if (isBrowsableArchive(localEntry)) {
                            if (newTab) newTab(FsPath.zipRoot(path), activate = false) else navigate(FsPath.zipRoot(path))
                        } else {
                            val parent = FsPath.parent(path)
                            if (newTab && parent != null) {
                                newTab(parent, activate = true)
                            } else {
                                if (parent != null && tab.path != parent) navigate(parent, select = path)
                                else if (parent != null) updateTab(tab.id) { it.copy(selection = setOf(path), anchor = path, focused = path) }
                                openFile(path, displayName = localEntry.name)
                            }
                        }
                        return@launch
                    }
                    if (newTab) newTab(path, activate = false) else navigate(path)
                    return@launch
                }
                val stat = withContext(Dispatchers.IO) { runCatching { repo.fs(path).stat(path) }.getOrNull() }
                if (stat != null && !stat.isDir) {
                    val parent = FsPath.parent(path)
                    if (newTab && parent != null) {
                        newTab(parent, activate = true)
                    } else {
                        if (parent != null && tab.path != parent) navigate(parent, select = path)
                        else if (parent != null) updateTab(tab.id) { it.copy(selection = setOf(path), anchor = path, focused = path) }
                        openFile(path, displayName = stat.name)
                    }
                } else {
                    if (newTab) newTab(path, activate = false) else navigate(path)
                }
            } finally {
                pendingPinOpens.decrementAndGet()
            }
        }
    }

    fun movePin(path: String, delta: Int) {
        val l = currentPins().toMutableList()
        val i = l.indexOf(path)
        val j = i + delta
        if (i < 0 || j !in l.indices) return
        l.add(j, l.removeAt(i))
        setPins(l)
    }

    private fun setPins(l: List<String>) {
        val prev = _state.value.pins.toSet()
        settings.pins = l
        if (l.any { it !in prev }) lastDirectoryScanCompletedMs.set(-1L)
        _state.update { it.copy(pins = l) }
    }

    private fun pruneDeletedPins(deletedPaths: Collection<String>) {
        val normalizedDeleted = deletedPaths.map { FsPath.normalize(it) }
        if (normalizedDeleted.isEmpty()) return
        val cur = currentPins()
        val remaining = cur.filter { pin ->
            val normPin = FsPath.normalize(pin)
            normalizedDeleted.none { del -> FsPath.isWithin(del, normPin) }
        }
        if (remaining != cur) {
            setPins(remaining)
        }
    }

    // ---------------------------------------------------------------- operations

    private fun <T> launchOp(
        title: String,
        work: suspend (report: (Progress) -> Unit) -> T,
        onPasswordRequired: ((ZipPasswordRequiredException) -> Unit)? = null,
        after: (T) -> Unit = {},
    ) {
        val id = ++opSeq
        _ops.update { it + OpStatus(id, Progress(title)) }
        opJobs[id] = viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    com.droid.wayfinder.data.settings.CacheJanitor.pruneIfDue(AppDirs.cache)
                    work { p -> _ops.update { list -> list.map { if (it.id == id) it.copy(progress = p) else it } } }
                }
                after(result)
            } catch (e: CancellationException) {
                toast("Cancelled")
            } catch (e: ZipPasswordRequiredException) {
                if (e.wrongPassword) repo.zip.clearPassword(e.archivePath, e.targetInnerPath)
                if (onPasswordRequired != null) onPasswordRequired(e)
                else toast(e.message ?: "$title failed")
            } catch (e: Throwable) {
                toast(e.message ?: "$title failed")
            } finally {
                opJobs.remove(id)
                _ops.update { list -> list.filter { it.id != id } }
                refreshAll()
            }
        }
    }

    fun cancelOp(id: Long) { opJobs[id]?.cancel() }

    private fun selectionPaths(): List<String> = tab.selectedEntries(hidden).map { it.path }

    fun copy() = clip(false)
    fun cut() = clip(true)

    private fun clip(cut: Boolean) {
        val p = selectionPaths().filter { !FsPath.isVirtual(it) }
        if (p.isEmpty()) return
        if (cut && p.any { FsPath.isZip(it) }) { toast(str(com.droid.wayfinder.R.string.toast_archive_copy_only)); return }
        if (cut && p.any { trash.isInTrash(it) }) return
        _state.update { it.copy(clipboard = Clipboard(p, cut)) }
        FileClipboard.write(p.filter { FsPath.isLocalFile(it) }, cut)
        toast(if (cut) icuStr(com.droid.wayfinder.R.string.toast_clipboard_cut_plural, p.size) else icuStr(com.droid.wayfinder.R.string.toast_clipboard_copy_plural, p.size))
    }

    fun paste() {
        // Files copied in another app since our last copy/cut win over the in-app clipboard.
        val own = _state.value.clipboard
        val external = FileClipboard.read()
            ?.takeIf { it.paths != own?.paths?.filter { p -> FsPath.isLocalFile(p) } }
        val c = external?.let { Clipboard(it.paths, it.cut) } ?: own ?: return
        val dest = tab.path
        if (FsPath.isReadOnly(dest) || trash.isInTrash(dest)) { toast(if (FsPath.isZip(dest)) str(com.droid.wayfinder.R.string.toast_archives_read_only) else str(com.droid.wayfinder.R.string.toast_cannot_paste_here)); return }
        transferWithPrompt(c.paths, dest, move = c.cut)
    }

    fun dropOn(targetDir: String, paths: List<String>, copy: Boolean) {
        // Dropping onto Starred or a color tag marks the items instead of moving them.
        if (targetDir == FsPath.STARRED_ROOT) {
            val markable = paths.filter { !FsPath.isVirtual(it) && !trash.isInTrash(it) }
            if (markable.isEmpty()) return
            SharedUi.updateMarks { m -> m.copy(starred = m.starred + markable) }
            toast(str(com.droid.wayfinder.R.string.toast_added_to_starred)); return
        }
        FsPath.tagOf(targetDir)?.let { t ->
            val markable = paths.filter { !FsPath.isVirtual(it) && !trash.isInTrash(it) }
            if (markable.isEmpty()) return
            SharedUi.updateMarks { m -> m.copy(tags = m.tags + markable.associateWith { p -> m.tagsOf(p) + t }) }
            toast(str(com.droid.wayfinder.R.string.toast_tagged_color, t.label)); return
        }
        if (targetDir == FsPath.TRASH_ROOT) {
            val local = paths.filter { !FsPath.isRemote(it) && !trash.isInTrash(it) }
            if (local.isNotEmpty()) moveToTrash(local)
            return
        }
        val dest = targetDir
        val real = paths.filter { p -> FsPath.parent(p) != dest && !FsPath.isWithin(p, dest) }
        if (FsPath.isZip(dest)) { toast(str(com.droid.wayfinder.R.string.toast_archives_read_only)); return }
        if (real.isEmpty() || FsPath.isVirtual(dest) || trash.isInTrash(dest)) return
        // Items dragged out of an archive or Trash are always copied so slots/archives stay intact.
        transferWithPrompt(real, dest, move = !copy && real.none { FsPath.isZip(it) || trash.isInTrash(it) })
    }

    private fun transferWithPrompt(sources: List<String>, dest: String, move: Boolean) {
        viewModelScope.launch {
            val names = withContext(Dispatchers.IO) {
                try { fileOps.conflicts(sources.filter { FsPath.parent(it) != dest }, dest) } catch (_: Exception) { emptyList() }
            }
            if (names.isEmpty()) runTransfer(sources, dest, move, Conflict.KeepBoth)
            else showDialog(Dialog.ConflictPrompt(sources, dest, move, names))
        }
    }

    fun resolveConflict(d: Dialog.ConflictPrompt, how: Conflict) {
        dismissDialog()
        runTransfer(d.sources, d.dest, d.move, how)
    }

    private fun runTransfer(sources: List<String>, dest: String, move: Boolean, how: Conflict) {
        launchOp(
            title = if (move) str(com.droid.wayfinder.R.string.op_moving) else str(com.droid.wayfinder.R.string.op_copying),
            work = { report ->
                for (src in sources) {
                    if (FsPath.isZip(src) && repo.zip.needsPassword(src)) {
                        val split = FsPath.zipSplit(src)
                        throw ZipPasswordRequiredException(
                            archivePath = split?.first ?: src,
                            wrongPassword = false,
                            targetInnerPath = repo.zip.firstLockedInnerPath(src) ?: split?.second?.ifEmpty { null },
                        )
                    }
                }
                fileOps.transfer(sources, dest, move, how, report)
            },
            onPasswordRequired = { e ->
                promptZipPassword(
                    archivePath = e.archivePath,
                    targetInnerPath = e.targetInnerPath,
                    error = zipPasswordErrorMessage(e),
                ) { runTransfer(sources, dest, move, how) }
            },
        ) { res ->
            if (res.isNotEmpty()) {
                record(if (move) Undo.Moves(res) else Undo.Created(res.map { it.target }))
                if (move) remapMarks(res.map { it.source to it.target })
                if (move) {
                    _state.update { it.copy(clipboard = null) }
                    editIndex { index, roots -> res.fold(index) { idx, r -> idx.renamed(r.source, r.target, roots) } }
                }
                // Select the results in whichever visible pane shows the destination (e.g. the other pane after F5/F6).
                val s = _state.value
                val target = listOfNotNull(s.active, s.otherPane).firstOrNull { it.path == dest } ?: s.active
                updateTab(target.id) { it.copy(selection = res.map { r -> r.target }.toSet()) }
            }
        }
    }

    fun requestDelete(permanent: Boolean = false) {
        val paths = selectionPaths()
        if (paths.isEmpty()) return
        if (paths.any { FsPath.isZip(it) }) { toast(str(com.droid.wayfinder.R.string.toast_archives_read_only)); return }
        val p = tab.path
        // Network and provider items can't go to the local Trash.
        val mustBePermanent = permanent || FsPath.isRemote(p) || paths.any { FsPath.isRemote(it) } || trash.isInTrash(p) || paths.any { trash.isInTrash(it) }
        if (mustBePermanent) showDialog(Dialog.Delete(paths)) else moveToTrash(paths)
    }

    private fun moveToTrash(paths: List<String>) {
        val title = str(com.droid.wayfinder.R.string.op_moving_to_trash)
        launchOp(title, { _ -> runCatching { trash.moveToTrash(paths) } }) { outcome ->
            val res = outcome.getOrElse { e ->
                // Some locations have no trash (e.g. /tmp): say why, then offer permanent deletion.
                toast(e.message ?: "$title failed")
                showDialog(Dialog.Delete(paths))
                return@launchOp
            }
            if (res.isNotEmpty()) record(Undo.TrashOp(res))
            editIndex { index, _ -> paths.fold(index) { idx, p -> idx.removedWithin(p) } }
            val moved = if (paths.size == 1) str(com.droid.wayfinder.R.string.toast_moved_single_to_trash, FsPath.name(paths[0]))
            else icuStr(com.droid.wayfinder.R.string.toast_moved_many_to_trash_plural, paths.size)
            // Items that went to another drive's trash are not reported back, so they can't be restored here.
            toast(
                if (res.size < paths.size) "$moved. Restore from that drive's trash." else moved,
                undo = res.isNotEmpty(),
            )
        }
    }

    fun confirmDelete(paths: List<String>) {
        dismissDialog()
        val originals = paths.mapNotNull { trash.originalOf(it) }
        launchOp(str(com.droid.wayfinder.R.string.op_deleting), { report ->
            paths.forEach { p -> if (trash.isInTrash(p)) trash.deletePermanently(p) else fileOps.deletePermanently(listOf(p), report) }
        }) {
            pruneDeletedPins(paths + originals)
            editIndex { index, _ -> paths.fold(index) { idx, p -> idx.removedWithin(p) } }
        }
    }

    fun isInTrash(path: String): Boolean = trash.isInTrash(path)
    fun canRestoreFromTrash(path: String): Boolean = trash.originalOf(path) != null
    internal fun trashBreadcrumbs(path: String): List<Pair<String, String>>? =
        trash.breadcrumbsOf(path, str(com.droid.wayfinder.R.string.nav_trash))

    fun restoreFromTrash() {
        val paths = selectionPaths().filter { trash.originalOf(it) != null }
        if (paths.isEmpty()) return
        launchOp(str(com.droid.wayfinder.R.string.op_restoring), { _ -> paths.map { trash.restore(it) } }) { toast(icuStr(com.droid.wayfinder.R.string.toast_restored_plural, it.size)) }
    }

    fun emptyTrash() { launchOp(str(com.droid.wayfinder.R.string.op_emptying_trash), { _ -> trash.empty() }) { toast(str(com.droid.wayfinder.R.string.toast_trash_emptied)) } }

    fun requestRename() {
        val e = tab.selectedEntries(hidden).singleOrNull() ?: tab.focused?.let { f -> tab.visible(hidden).firstOrNull { it.path == f } } ?: return
        if (e.isServer || e.isShare || trash.isInTrash(e.path) || FsPath.isZip(e.path)) return
        showDialog(Dialog.Rename(e.path, e.name))
    }

    fun rename(path: String, newName: String) {
        dismissDialog()
        if (trash.isInTrash(path) || FsPath.isReadOnly(path)) return
        val name = newName.trim()
        if (name.isEmpty() || name == FsPath.name(path)) return
        FsPath.nameError(name)?.let { toast(it); return }
        launchOp(str(com.droid.wayfinder.R.string.op_renaming), { _ -> repo.fs(path).rename(path, name) }) { to ->
            record(Undo.Renames(listOf(path to to)))
            remapMarks(listOf(path to to))
            updateTab(tab.id) { it.copy(selection = setOf(to), focused = to, anchor = to) }
        }
    }

    /** Ctrl+Shift+R: batch rename the selection (all visible items when nothing is selected). */
    fun requestBatchRename() {
        val t = tab
        if (FsPath.isReadOnly(t.path) || trash.isInTrash(t.path)) return
        val items = t.selectedEntries(hidden).ifEmpty { t.visible(hidden) }.filter { !it.isServer && !it.isShare }
        if (items.isEmpty()) return
        showDialog(Dialog.BatchRename(t.path, items, t.entries.map { it.name }))
    }

    /** Applies a batch rename plan (old name → new name within [dir]) as one undoable step. */
    fun batchRename(dir: String, plan: List<RenamePlan>) {
        dismissDialog()
        if (FsPath.isReadOnly(dir) || trash.isInTrash(dir)) return
        if (plan.any { it.changed && (it.conflict != null || FsPath.nameError(it.new) != null || !FsPath.isSafeName(it.old)) }) {
            toast(str(com.droid.wayfinder.R.string.toast_invalid_batch_names)); return
        }
        val pairs = plan.filter { it.changed }.map { FsPath.child(dir, it.old) to FsPath.child(dir, it.new) }
        if (pairs.isEmpty()) return
        launchOp(str(com.droid.wayfinder.R.string.op_renaming), { _ -> applyRenames(pairs) }) { done ->
            record(Undo.Renames(done))
            val targets = done.map { it.second }.toSet()
            updateTab(tab.id) { it.copy(selection = targets) }
            toast(icuStr(com.droid.wayfinder.R.string.toast_renamed_plural, done.size))
        }
    }

    /**
     * Renames each `first` to the file name of `second` (same folder). Goes through temporary names so that
     * swaps and case-only changes work; returns the pairs actually applied.
     */
    private fun applyRenames(pairs: List<Pair<String, String>>): List<Pair<String, String>> {
        val tmp = pairs.mapIndexed { i, (from, _) ->
            val fs = repo.fs(from)
            from to fs.rename(from, ".wf-rename-${System.nanoTime()}-$i")
        }
        val out = ArrayList<Pair<String, String>>()
        var error: Exception? = null
        tmp.forEachIndexed { i, (from, t) ->
            val wanted = FsPath.name(pairs[i].second)
            try {
                out += from to repo.fs(t).rename(t, wanted)
            } catch (e: Exception) {
                // Put it back under its original name so nothing is left with a temporary name.
                runCatching { repo.fs(t).rename(t, FsPath.name(from)) }
                error = error ?: e
            }
        }
        val err = error
        if (err != null && out.isEmpty()) throw err
        error?.let { toast(it.message ?: str(com.droid.wayfinder.R.string.toast_rename_partial_error)) }
        remapMarks(out)
        return out
    }

    /** Ctrl+D: duplicate the selection next to the originals ("name copy.ext"). */
    fun duplicate() {
        val paths = selectionPaths().filter { !FsPath.isReadOnly(it) && !trash.isInTrash(it) }
        val t = tab
        if (paths.isEmpty() || FsPath.isReadOnly(t.path) || trash.isInTrash(t.path)) return
        launchOp("Duplicating", { report -> fileOps.duplicate(paths, report) }) { out ->
            record(Undo.Created(out))
            updateTab(t.id) { it.copy(selection = out.toSet(), focused = out.lastOrNull(), anchor = out.firstOrNull()) }
        }
    }

    fun requestNewItem(folder: Boolean) = requestNewItem(if (folder) NewItemKind.Folder else NewItemKind.TextFile)

    fun requestNewItem(kind: NewItemKind) {
        if (FsPath.isReadOnly(tab.path) || trash.isInTrash(tab.path)) { if (FsPath.isZip(tab.path)) toast("Archives are read-only"); return }
        // Templates and links are made on this computer only.
        if (kind !in listOf(NewItemKind.Folder, NewItemKind.TextFile, NewItemKind.EmptyFile) && !FsPath.isLocalFile(tab.path)) return
        showDialog(Dialog.NewItem(kind))
    }

    /** Templates for the "Create New" menu, read off the UI thread; empty until [prefetchTemplates] has run. */
    private val newTemplatesState = androidx.compose.runtime.mutableStateOf<List<Pair<NewTemplate, java.io.File?>>>(emptyList())
    val newTemplates: List<Pair<NewTemplate, java.io.File?>> get() = newTemplatesState.value

    fun prefetchTemplates() {
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) {
                val home = AppDirs.home.path
                val userDirs = runCatching { java.io.File(home, ".config/user-dirs.dirs").readText() }.getOrNull()
                NewTemplates.scan(NewTemplates.folders(home, userDirs, System.getenv()))
                    .map { it to it.icon?.let(DesktopOpen::iconFile) }
            }
            newTemplatesState.value = found
        }
    }

    fun createItem(name: String, folder: Boolean) = createItem(name, if (folder) NewItemKind.Folder else NewItemKind.TextFile)

    /** [extra] is the URL or target path of a link kind. */
    fun createItem(name: String, kind: NewItemKind, extra: String = "", folderColor: ColorTag? = null) {
        val folder = kind == NewItemKind.Folder
        dismissDialog()
        val n = name.trim()
        if (n.isEmpty()) return
        // Typed names must stay inside the current folder ("../x", "a/b", NUL, ...).
        FsPath.nameError(n)?.let { toast(it); return }
        val dir = tab.path
        if (FsPath.isReadOnly(dir) || trash.isInTrash(dir)) return
        val finalName = when (kind) {
            is NewItemKind.Template -> NewTemplates.nameWithExtension(n, kind.ext)
            NewItemKind.LinkUrl -> NewTemplates.nameWithExtension(n, "desktop")
            else -> n
        }
        FsPath.nameError(finalName)?.let { toast(it); return }
        launchOp("Creating", { _ ->
            val target = FsPath.child(dir, finalName)
            val fs = repo.fs(dir)
            if (fs.exists(target)) throw java.io.IOException("\"$finalName\" already exists")
            when (kind) {
                NewItemKind.Folder -> fs.mkdir(target)
                NewItemKind.TextFile, NewItemKind.EmptyFile -> fs.createFile(target)
                NewItemKind.Html -> fs.openOutput(target).use { it.write(NewTemplates.HTML_SKELETON.toByteArray()) }
                is NewItemKind.Template -> {
                    if (!FsPath.isLocalFile(dir)) throw java.io.IOException("Templates work in folders on this computer only")
                    val out = java.io.File(target).toPath()
                    java.nio.file.Files.copy(java.io.File(kind.source).toPath(), out)
                    // System templates are read-only: the copy belongs to the user.
                    java.io.File(target).setWritable(true, true)
                }
                NewItemKind.LinkUrl -> {
                    if (!FsPath.isLocalFile(dir)) throw java.io.IOException("Links work in folders on this computer only")
                    java.io.File(target).writeText(NewTemplates.linkFileText(finalName.removeSuffix(".desktop"), extra.trim()))
                }
                NewItemKind.LinkPath -> {
                    if (!FsPath.isLocalFile(dir)) throw java.io.IOException("Links work in folders on this computer only")
                    java.nio.file.Files.createSymbolicLink(java.io.File(target).toPath(), java.nio.file.Paths.get(extra.trim()))
                }
            }
            target
        }) { target ->
            record(Undo.Created(listOf(target)))
            if (folder && folderColor != null) toggleTag(folderColor, listOf(target))
            if (folder) {
                editIndex { index, roots ->
                    val norm = FsPath.normalize(target)
                    val entry = IndexedDirectory(
                        path = norm,
                        name = FsPath.name(norm),
                        isHidden = FsPath.name(norm).startsWith(".") || hasHiddenSegment(norm),
                        depth = DirectoryIndex.depthRelativeToRoots(norm, roots),
                        source = DirectorySource.VISITED,
                    )
                    index.withEntries(listOf(entry))
                }
            }
            updateTab(tab.id) { it.copy(selection = setOf(target), focused = target, anchor = target) }
        }
    }

    fun requestCompress() {
        val paths = selectionPaths()
        if (paths.isEmpty() || FsPath.isReadOnly(tab.path) || trash.isInTrash(tab.path) || paths.any { trash.isInTrash(it) }) return
        val suggested = if (paths.size == 1) FsPath.name(paths[0]).substringBeforeLast('.', FsPath.name(paths[0])) else FsPath.name(tab.path).ifEmpty { "Archive" }
        showDialog(Dialog.Compress(paths, suggested))
    }

    fun compress(sources: List<String>, name: String, options: ZipCompressOptions = ZipCompressOptions()) {
        dismissDialog()
        val dir = tab.path
        if (FsPath.isReadOnly(dir) || trash.isInTrash(dir) || sources.any { trash.isInTrash(it) }) return
        val wanted = name.trim().removeSuffix(".zip") + ".zip"
        FsPath.nameError(wanted)?.let { toast(it); return }
        launchOp("Compressing", { report ->
            val fileName = fileOps.uniqueName(dir, wanted)
            fileOps.compress(sources, FsPath.child(dir, fileName), options, report)
        }) { zip ->
            record(Undo.Created(listOf(zip)))
            updateTab(tab.id) { it.copy(selection = setOf(zip), focused = zip) }
        }
    }

    fun extractSelection() {
        val z = tab.selectedEntries(hidden).filter { isBrowsableArchive(it) }
        if (z.isEmpty() || FsPath.isReadOnly(tab.path) || trash.isInTrash(tab.path) || z.any { trash.isInTrash(it.path) }) return
        extractArchives(z, tab.path, emptyList())
    }

    private fun extractArchives(
        remaining: List<FileEntry>,
        dir: String,
        doneSoFar: List<String>,
        preStagedRemote: Pair<String, File>? = null,
    ) {
        if (remaining.isEmpty()) {
            clearStagedRemoteZip()
            if (doneSoFar.isNotEmpty()) {
                record(Undo.Created(doneSoFar))
                updateTab(tab.id) { it.copy(selection = doneSoFar.toSet()) }
            }
            return
        }
        var idx = 0
        val newlyDone = ArrayList<String>()
        launchOp(
            title = "Extracting",
            work = { report ->
                while (idx < remaining.size) {
                    val item = remaining[idx]
                    val staged = preStagedRemote?.takeIf { it.first == item.path }?.second
                    val remoteStamp = if (FsPath.isLocal(item.path)) null else (item.modified * 31 + item.size)
                    if (staged == null && FsPath.isLocal(item.path) && repo.zip.needsPassword(item.path)) {
                        throw ZipPasswordRequiredException(
                            archivePath = item.path,
                            wrongPassword = false,
                            targetInnerPath = repo.zip.firstLockedInnerPath(item.path),
                        )
                    }
                    try {
                        newlyDone += fileOps.extract(
                            zipPath = item.path,
                            destDir = dir,
                            onProgress = report,
                            stagedLocalArchive = staged,
                            remoteStamp = remoteStamp,
                        )
                        if (staged != null) {
                            if (stagedRemoteZip?.second == staged) stagedRemoteZip = null
                            runCatching { staged.delete() }
                        }
                    } catch (e: ZipPasswordRequiredException) {
                        throw e
                    } catch (t: Throwable) {
                        if (staged != null) {
                            if (stagedRemoteZip?.second == staged) stagedRemoteZip = null
                            runCatching { staged.delete() }
                        }
                        throw t
                    }
                    idx++
                }
                doneSoFar + newlyDone
            },
            onPasswordRequired = { e ->
                val combined = doneSoFar + newlyDone
                val rest = remaining.drop(idx)
                val lockedEntry = rest.firstOrNull()
                val remoteStamp = lockedEntry?.takeIf { !FsPath.isLocal(it.path) }?.let { it.modified * 31 + it.size }
                promptZipPassword(
                    archivePath = e.archivePath,
                    targetInnerPath = e.targetInnerPath,
                    remoteStamp = remoteStamp,
                    error = zipPasswordErrorMessage(e),
                    onCancel = {
                        clearStagedRemoteZip()
                        if (combined.isNotEmpty()) {
                            record(Undo.Created(combined))
                            updateTab(tab.id) { it.copy(selection = combined.toSet()) }
                        }
                    },
                ) {
                    extractArchives(rest, dir, combined, preStagedRemote = stagedRemoteZip)
                }
            },
        ) { out ->
            if (out.isNotEmpty()) {
                record(Undo.Created(out))
                updateTab(tab.id) { it.copy(selection = out.toSet()) }
            }
        }
    }

    fun copyPathToClipboard() {
        val p = selectionPaths().ifEmpty { listOf(tab.path) }
        emit(UiEvent.CopyText(p.joinToString("\n")))
    }

    fun showProperties() {
        val sel = tab.selectedEntries(hidden)
        viewModelScope.launch {
            val entries = sel.ifEmpty {
                listOfNotNull(withContext(Dispatchers.IO) { try { repo.fs(tab.path).stat(tab.path) } catch (_: Exception) { null } })
            }
            if (entries.isEmpty()) return@launch
            fun patch(f: (Dialog.Properties) -> Dialog.Properties) =
                _state.update { s -> (s.dialog as? Dialog.Properties)?.takeIf { it.entries == entries }?.let { s.copy(dialog = f(it)) } ?: s }
            val single = entries.singleOrNull()
            val regularFile = single != null && !single.isDir && !single.isServer && !single.isShare
            val media = regularFile && (single!!.kind == FileKind.Video || single.kind == FileKind.Audio)
            val image = regularFile && !media && com.droid.wayfinder.data.media.ImageInspector.isInspectableImage(single!!)

            val quick = viewModelScope.async(Dispatchers.IO) {
                runCatching {
                    when {
                        single != null && FsPath.isLocalFile(single.path) -> FileInfo.lstat(single.path) to FileInfo.space(single.path)
                        entries.all { FsPath.isLocalFile(it.path) } -> null to FileInfo.space(entries.first().path)
                        else -> null to null
                    }
                }.getOrDefault(null to null)
            }
            mediaJob?.cancel()
            imageJob?.cancel()
            val mediaResult = if (media) viewModelScope.async(Dispatchers.IO) { inspectOrNull { inspectMediaEntry(single!!) } } else null
            val imageResult = if (image) viewModelScope.async(Dispatchers.IO) { inspectOrNull { inspectImageEntry(single!!) } } else null
            mediaJob = mediaResult
            imageJob = imageResult

            fun Dialog.Properties.withMedia(info: com.droid.wayfinder.data.media.MediaInfo?) = copy(
                mediaInfo = info, mediaLoading = false,
                mediaError = if (info == null) str(com.droid.wayfinder.R.string.properties_media_unavailable) else null,
            )
            fun Dialog.Properties.withImage(info: com.droid.wayfinder.data.media.ImageInfo?) = copy(
                imageInfo = info, imageLoading = false,
                imageError = if (info == null) str(com.droid.wayfinder.R.string.properties_image_unavailable) else null,
            )

            // Wait briefly so a local file's dialog opens at its final size.
            withTimeoutOrNull(150) {
                quick.await()
                mediaResult?.await()
                imageResult?.await()
            }
            // patch() only changes an open dialog, so results that are already in go into the first one.
            var first = Dialog.Properties(entries, mediaLoading = media, imageLoading = image)
            if (quick.isCompleted) quick.await().let { first = first.copy(posix = it.first, space = it.second) }
            if (mediaResult?.isCompleted == true) first = first.withMedia(mediaResult.await())
            if (imageResult?.isCompleted == true) first = first.withImage(imageResult.await())
            showDialog(first)
            if (first.posix == null && first.space == null) launch {
                val (posix, space) = quick.await()
                patch { it.copy(posix = posix, space = space) }
            }
            if (first.mediaLoading) launch { val info = mediaResult!!.await(); patch { it.withMedia(info) } }
            if (first.imageLoading) launch { val info = imageResult!!.await(); patch { it.withImage(info) } }

            if (regularFile) {
                patch { it.copy(hashProgress = "Computing SHA-256 & CRC32…") }
                hashJob?.cancel()
                hashJob = viewModelScope.launch {
                    try {
                        val sums = withContext(Dispatchers.IO) {
                            FileInfo.checksums(repo.fs(single!!.path).openInput(single.path)) { done ->
                                val pct = if (single!!.size > 0) " ${(done * 100 / single!!.size).coerceIn(0, 100)}%" else ""
                                patch { it.copy(hashProgress = "Computing SHA-256 & CRC32…$pct") }
                            }
                        }
                        patch { it.copy(checksums = sums, hashProgress = null) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        patch { it.copy(hashProgress = "Couldn't read file: ${e.message}") }
                    }
                }
            }
            val (bytes, items) = withContext(Dispatchers.IO) {
                try { fileOps.measure(entries.map { it.path }) } catch (_: Exception) { 0L to 0 }
            }
            patch { it.copy(bytes = bytes, items = items) }
        }
    }

    fun copyValue(text: String, what: String) = emit(UiEvent.CopyText(text, what))

    private suspend fun <T> inspectOrNull(inspect: suspend () -> T?): T? = try {
        inspect()
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        null
    } catch (_: Exception) {
        null
    }

    private suspend fun inspectMediaEntry(entry: FileEntry): com.droid.wayfinder.data.media.MediaInfo? =
        if (FsPath.isLocalFile(entry.path)) {
            com.droid.wayfinder.data.media.MediaInspector.inspectFile(File(entry.path))
        } else {
            com.droid.wayfinder.data.media.MediaInspector.inspectStream(
                fileName = entry.name,
                fileSizeBytes = entry.size,
                openInput = { repo.fs(entry.path).openInput(entry.path) },
            )
        }

    private suspend fun inspectImageEntry(entry: FileEntry): com.droid.wayfinder.data.media.ImageInfo? =
        if (FsPath.isLocalFile(entry.path)) {
            com.droid.wayfinder.data.media.ImageInspector.inspectFile(File(entry.path))
        } else {
            com.droid.wayfinder.data.media.ImageInspector.inspectStream(openInput = { repo.fs(entry.path).openInput(entry.path) })
        }

    // ---------------------------------------------------------------- undo / redo

    private fun syncUndo() = _state.update { it.copy(canUndo = undoStack.isNotEmpty(), canRedo = redoStack.isNotEmpty()) }

    /** Records a new user operation: it becomes undoable and invalidates the redo history. */
    private fun record(u: Undo) {
        undoStack.addLast(u)
        while (undoStack.size > 50) undoStack.removeFirst()
        redoStack.clear()
        syncUndo()
    }

    fun undo() = replay(undoStack, redoStack, "Undoing")
    fun redo() = replay(redoStack, undoStack, "Redoing")

    private fun replay(from: ArrayDeque<Undo>, to: ArrayDeque<Undo>, title: String) {
        val u = from.removeLastOrNull() ?: return
        if (u is Undo.SidebarModuleToggle) {
            setSidebarModuleVisible(u.module, u.previousVisible, withUndoToast = false)
            to.addLast(Undo.SidebarModuleToggle(u.module, !u.previousVisible))
            syncUndo()
            return
        }
        if (u is Undo.DefaultApp) {
            viewModelScope.launch {
                withContext(Dispatchers.IO) { mimeDefaults.set(u.type, u.restoreId) }
                to.addLast(Undo.DefaultApp(u.type, restoreId = u.otherId, otherId = u.restoreId))
                syncUndo()
            }
            syncUndo()
            return
        }
        syncUndo()
        launchOp(title, { report -> reverse(u, report) }) { inverse ->
            if (inverse != null) to.addLast(inverse)
            syncUndo()
        }
    }

    /** Reverses [u] on disk and returns the record that would reverse it again (null if not reversible). */
    private suspend fun reverse(u: Undo, report: (Progress) -> Unit): Undo? = when (u) {
        is Undo.SidebarModuleToggle -> {
            setSidebarModuleVisible(u.module, u.previousVisible, withUndoToast = false)
            Undo.SidebarModuleToggle(u.module, !u.previousVisible)
        }
        is Undo.DefaultApp -> null // replay() handles it without an operation
        is Undo.Renames -> Undo.Renames(applyRenames(u.pairs.map { (from, to) -> to to from }))
        is Undo.Moves -> Undo.Moves(
            u.items.groupBy { FsPath.parent(it.source)!! }.flatMap { (dir, list) ->
                fileOps.transfer(list.map { it.target }, dir, true, Conflict.KeepBoth, report)
            }.also { back -> remapMarks(back.map { it.source to it.target }) },
        )
        is Undo.TrashOp -> Undo.Created(u.items.map { trash.restore(it.trashed) })
        is Undo.Created -> {
            // Local items go to the Trash so the step can be redone; network items are deleted.
            val (remote, local) = u.paths.partition { FsPath.isRemote(it) }
            if (remote.isNotEmpty()) fileOps.deletePermanently(remote, report)
            if (local.isEmpty()) null else Undo.TrashOp(trash.moveToTrash(local))
        }
    }

    // ---------------------------------------------------------------- servers (SMB, WebDAV, FTP)

    fun showConnectDialog(initial: ConnectConfig? = null) = showDialog(Dialog.Connect(initial))

    /** Connect dialog values for a saved server (the stored password is reused when the field is left empty). */
    fun connectConfigFor(sv: SavedServer) =
        ConnectConfig(sv.protocol, sv.host, sv.port, sv.path, sv.user, "", sv.domain, sv.guest, sv.alias, remember = sv.hasPassword || sv.guest)

    private fun liveFs(proto: Protocol): RemoteFileSystem = when {
        proto == Protocol.SMB -> smb
        proto.isWebDav -> dav
        else -> ftp
    }

    private fun disconnectKey(key: String) {
        val proto = if (key.contains("://")) RemoteUri.protocolOf(key) else Protocol.SMB
        proto?.let { liveFs(it).disconnect(key) }
    }

    /** Credentials from the dialog; an empty password falls back to the remembered one for the same user. */
    private fun effectiveCred(cfg: ConnectConfig): SmbCred {
        val c = cfg.cred
        if (cfg.guest || c.password.isNotEmpty() || c.user.isBlank()) return c
        val saved = servers.get(cfg.address.credKey)
        return if (saved != null && saved.user == c.user) c.copy(password = saved.password) else c
    }

    /** "Test connection": signs in on a throw-away connection and lists the location; returns the latency in ms. */
    suspend fun testConnection(cfg: ConnectConfig): Result<Long> = withContext(Dispatchers.IO) {
        val addr = cfg.address
        if (!RemoteUri.isValidHost(addr.host)) return@withContext Result.failure(java.io.IOException("Enter a valid server address"))
        val cred = effectiveCred(cfg)
        val creds = CredentialProvider { cred }
        val fs: RemoteFileSystem = when {
            addr.protocol == Protocol.SMB -> SmbFileSystem(creds)
            addr.protocol.isWebDav -> WebDavFileSystem(creds)
            else -> FtpFileSystem(creds)
        }
        val t0 = System.nanoTime()
        try {
            fs.list(addr.rootPath)
            Result.success((System.nanoTime() - t0) / 1_000_000)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RemoteAuthException) {
            Result.failure(java.io.IOException(if (cred.user.isBlank()) "The server requires a user name and password" else "Sign-in failed: check the user name and password"))
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { fs.disconnect(addr.credKey) }
        }
    }

    /** "Connect & Mount": remembers the server (alias, credentials), shows it in the sidebar and opens it. */
    fun connectMount(cfg: ConnectConfig) {
        val addr = cfg.address
        if (!RemoteUri.isValidHost(addr.host)) { toast(str(com.droid.wayfinder.R.string.toast_invalid_server_address)); return }
        returnToSettingsSection = null
        showDialog(null)
        val cred = effectiveCred(cfg)
        servers.save(
            SavedServer(
                key = addr.credKey, user = cred.user, domain = cred.domain, hasPassword = false, protocol = addr.protocol,
                host = addr.host, port = addr.port, path = addr.path, alias = cfg.alias.trim(), guest = cfg.guest, mounted = true,
            ),
            cred, cfg.remember,
        )
        disconnectKey(addr.credKey)
        if (addr.protocol == Protocol.SMB) recentHosts += addr.authority
        refreshMounts()
        navigate(addr.rootPath)
    }

    /**
     * Address bar input for remote locations (`smb://`, `\\server\share`, `dav(s)://`, `http(s)://`, `ftp(s)://`,
     * `onedrive://`, `dropbox://`). User info in the URL becomes session credentials. Returns false if [input] isn't an address.
     */
    fun openAddress(input: String): Boolean {
        val t = input.trim()
        if (t.isEmpty() || t.length > DirectoryIndex.MAX_PATH_CHARS) return false
        if (t.any { it == '\u0000' || it < ' ' || it == '\u007f' }) return false
        if (FsPath.isOneDrive(t) || FsPath.isDropbox(t)) {
            val resolved = resolveAddress(t, _state.value, allowPrimaryRelativeFallback = false) ?: return false
            navigateValidatedFromAddress(resolved, allKnownRootPaths())
            return true
        }
        val a = RemoteUri.parse(t) ?: return false
        if (a.host == "." || a.host == "..") return false
        if (a.user != null) {
            val stored = servers.get(a.credKey)
            if (a.password != null || stored == null || stored.user != a.user) servers.putSession(a.credKey, SmbCred(a.user, a.password.orEmpty()))
            disconnectKey(a.credKey)
        }
        if (a.protocol == Protocol.SMB) { recentHosts += a.authority; _state.update { it.copy(network = networkEntries()) } }
        navigate(a.rootPath)
        return true
    }

    // ---------------------------------------------------------------- directory index & address autocomplete

    private fun allKnownRootPaths(s: AppState = _state.value): List<String> = buildList {
        s.roots.forEach { add(FsPath.normalize(it.path)) }
        s.mounts.forEach { add(FsPath.normalize(it.path)) }
        s.oneDriveAccounts.forEach { add(FsPath.normalize(it.rootPath)) }
        s.dropboxAccounts.forEach { add(FsPath.normalize(it.rootPath)) }
    }

    private fun isWithinKnownRoots(path: String, knownRoots: Collection<String>): Boolean {
        val norm = FsPath.normalize(path)
        val checkPath = if (FsPath.isLocal(norm)) FsPath.normalize(FsPath.zipSplit(norm)?.first ?: norm) else norm
        return knownRoots.any { FsPath.isWithin(it, checkPath) }
    }

    /**
     * Changes the folder index; [edit] gets the index and the sidebar roots of that moment. Edits run one at a time,
     * in order, so one queued before a server is removed can't bring its folders back afterwards.
     */
    private fun editIndex(edit: (DirectoryIndex, List<String>) -> DirectoryIndex): Job =
        viewModelScope.launch(indexEdits) { _directoryIndex.value = edit(_directoryIndex.value, allKnownRootPaths()) }

    private fun seedKnownDirectories(s: AppState): List<IndexedDirectory> {
        val knownRoots = allKnownRootPaths(s)
        return buildList {
            add(IndexedDirectory(FsPath.RECENTS_ROOT, "Recents", depth = 0, source = DirectorySource.VIRTUAL))
            add(IndexedDirectory(FsPath.STARRED_ROOT, "Starred", depth = 0, source = DirectorySource.VIRTUAL))
            add(IndexedDirectory(FsPath.TRASH_ROOT, "Trash", depth = 0, source = DirectorySource.VIRTUAL))
            add(IndexedDirectory(FsPath.SMB_ROOT, "Network", depth = 0, source = DirectorySource.VIRTUAL))
            ColorTag.entries.forEach { tag ->
                add(IndexedDirectory(FsPath.tagPath(tag), tag.label, depth = 0, source = DirectorySource.VIRTUAL))
            }
            s.roots.forEach { r ->
                add(IndexedDirectory(FsPath.normalize(r.path), r.label, depth = 0, source = DirectorySource.ROOT))
            }
            s.mounts.forEach { m ->
                add(IndexedDirectory(FsPath.normalize(m.path), m.label, depth = 0, source = DirectorySource.ROOT))
            }
            s.oneDriveAccounts.forEach { acc ->
                add(IndexedDirectory(FsPath.normalize(acc.rootPath), acc.sidebarTitle, depth = 0, source = DirectorySource.ROOT))
            }
            s.recentFolders.forEach { rf ->
                val norm = FsPath.normalize(rf)
                if (!FsPath.isVirtual(norm) && !trash.isInTrash(norm) &&
                    DirectoryIndex.isIndexablePath(norm) &&
                    isWithinKnownRoots(norm, knownRoots)
                ) {
                    add(
                        IndexedDirectory(
                            path = norm,
                            name = FsPath.name(norm),
                            isHidden = hasHiddenSegment(norm),
                            depth = DirectoryIndex.depthRelativeToRoots(norm, knownRoots),
                            source = DirectorySource.RECENT,
                        ),
                    )
                }
            }
        }
    }

    /** Seeds known roots/recents immediately and launches a bounded background BFS across local storage roots. */
    fun refreshDirectoryIndex(force: Boolean = true) {
        val snapshotState = _state.value
        val seeds = seedKnownDirectories(snapshotState)
        if (!force) {
            val lastMs = lastDirectoryScanCompletedMs.get()
            val recentlyScanned = lastMs >= 0L && directoryScanClockMs() - lastMs < directoryScanMinIntervalMs
            if (_directoryIndexing.value || recentlyScanned) {
                editIndex { index, _ -> index.withEntries(seeds) }
                return
            }
        }
        val gen = directoryIndexGen.incrementAndGet()
        directoryIndexJob?.cancel()
        editIndex { index, _ -> index.withEntries(seeds) }
        _directoryIndexing.value = true
        // Home and removable drives only: never walk the whole file system ("/").
        val localRoots = (listOf(primary) + snapshotState.roots.filter { it.removable }.map { it.path })
            .filter { FsPath.isLocalFile(it) }
        val pinCandidates = snapshotState.pins
        directoryIndexJob = viewModelScope.launch {
            try {
                // One thread: the walk must not compete with folder loads and thumbnails.
                val (pinnedDirs, scanned) = withContext(indexDispatcher) {
                    val ioCtx = kotlin.coroutines.coroutineContext
                    val overrideFs = FileRepository.localTestOverride
                    val rootPathsNow = allKnownRootPaths()
                    val pinsResolved = pinCandidates.mapNotNull { rawPin ->
                        val normPin = FsPath.normalize(rawPin)
                        if (!DirectoryIndex.isIndexablePath(normPin) ||
                            FsPath.isVirtual(normPin) ||
                            FsPath.isZip(normPin) ||
                            trash.isInTrash(normPin) ||
                            !isWithinKnownRoots(normPin, rootPathsNow)
                        ) {
                            return@mapNotNull null
                        }
                        val isDir = when {
                            FsPath.isLocalFile(normPin) && overrideFs == null ->
                                runCatching {
                                    java.nio.file.Files.isDirectory(
                                        java.nio.file.Paths.get(normPin),
                                        java.nio.file.LinkOption.NOFOLLOW_LINKS,
                                    )
                                }.getOrDefault(false)
                            FsPath.isLocalFile(normPin) -> runCatching {
                                val st = overrideFs?.stat(normPin)
                                st?.isDir == true && !st.isLink
                            }.getOrDefault(false)
                            else -> true
                        }
                        if (!isDir) null
                        else IndexedDirectory(
                            path = normPin,
                            name = FsPath.name(normPin),
                            isHidden = hasHiddenSegment(normPin),
                            depth = DirectoryIndex.depthRelativeToRoots(normPin, rootPathsNow),
                            source = DirectorySource.PINNED,
                        )
                    }
                    val walked = DirectoryIndex.scanLocalRoots(
                        roots = localRoots,
                        includeHidden = true,
                        listSubdirectories = overrideFs?.let { fs -> { dirPath -> fs.list(dirPath) } },
                        onShallowPass = { shallow ->
                            editIndex { index, _ ->
                                if (directoryIndexGen.get() == gen) index.withEntries(pinsResolved + shallow) else index
                            }
                        },
                        isActive = { ioCtx.isActive && directoryIndexGen.get() == gen },
                    )
                    pinsResolved to walked
                }
                if (directoryIndexGen.get() == gen) {
                    lastDirectoryScanCompletedMs.set(directoryScanClockMs())
                    // Awaited, so "not indexing" means the index is complete.
                    editIndex { index, _ ->
                        if (directoryIndexGen.get() == gen) index.withEntries(pinnedDirs + scanned) else index
                    }.join()
                }
            } finally {
                if (directoryIndexGen.get() == gen) {
                    _directoryIndexing.value = false
                }
            }
        }
    }

    /**
     * Triggered while editing the address bar: when [input] contains `/` beneath a resolvable folder,
     * asynchronously lists that parent folder once per edit session so completion works at arbitrary depth.
     */
    fun onAddressInputChanged(input: String) {
        if (input.length > DirectoryIndex.MAX_PATH_CHARS) return
        val normalized = input.trim().replace('\\', '/')
        if (!normalized.contains('/')) return
        val parentInput = normalized.substringBeforeLast('/').trim()
        if (parentInput.isEmpty()) return
        val sNow = _state.value
        val knownRoots = allKnownRootPaths(sNow)
        val parentPath = resolveAddress(parentInput, sNow)
            ?: parentInput.takeIf { FsPath.isRemote(it) }
                ?.let(FsPath::normalize)
                ?.takeIf { norm -> isWithinKnownRoots(norm, knownRoots) }
            ?: return
        if (!DirectoryIndex.isIndexablePath(parentPath) ||
            FsPath.isVirtual(parentPath) ||
            FsPath.isZip(parentPath) ||
            trash.isInTrash(parentPath) ||
            !isWithinKnownRoots(parentPath, knownRoots)
        ) {
            return
        }
        if (parentPath in liveListedParents || parentPath == activeAddressSegmentParent) return
        val segGen = addressSegmentGen.incrementAndGet()
        addressSegmentJob?.cancel()
        activeAddressSegmentParent = parentPath
        val isRemoteParent = FsPath.isRemote(parentPath)
        val debounceMs = if (isRemoteParent) remoteAddressDebounceMs else 0L
        val timeoutMs = remoteAddressTimeoutMs
        addressSegmentJob = viewModelScope.launch {
            try {
                if (debounceMs > 0L) {
                    withContext(Dispatchers.Default) { kotlinx.coroutines.delay(debounceMs) }
                }
                val children = withContext(Dispatchers.IO) {
                    if (isRemoteParent) {
                        kotlinx.coroutines.withTimeoutOrNull(timeoutMs) {
                            runCatching { repo.list(parentPath) }.getOrNull()
                        }
                    } else {
                        runCatching { repo.list(parentPath) }.getOrNull()
                    }
                } ?: return@launch
                if (addressSegmentGen.get() == segGen) {
                    if (liveListedParents.size >= 256) {
                        liveListedParents.iterator().let { if (it.hasNext()) { it.next(); it.remove() } }
                    }
                    liveListedParents.add(parentPath)
                    editIndex { index, roots -> if (isWithinKnownRoots(parentPath, roots)) index.withChildDirectories(parentPath, children, roots) else index }
                }
            } finally {
                if (addressSegmentGen.get() == segGen) {
                    activeAddressSegmentParent = null
                }
            }
        }
    }

    private fun isLocalTargetAllowedForAddress(target: String, rootPathsSnap: Collection<String>): Boolean {
        val localPart = FsPath.normalize(FsPath.zipSplit(target)?.first ?: target)
        return !FsPath.isLocal(localPart) || isWithinKnownRoots(localPart, rootPathsSnap)
    }

    private fun navigateValidatedFromAddress(target: String, rootPathsSnap: List<String>) {
        if (isLocalTargetAllowedForAddress(target, rootPathsSnap)) {
            navigate(target)
        } else {
            toast("Can't open this location")
            setAddressEditing(false)
        }
    }

    private fun isExplicitUncAddress(trimmed: String): Boolean {
        val rest = when {
            trimmed.startsWith("\\\\") -> trimmed.removePrefix("\\\\")
            trimmed.startsWith("//") -> trimmed.removePrefix("//")
            else -> return false
        }
        if (rest.isEmpty() || rest[0] == '/' || rest[0] == '\\') return false
        val auth = rest.substringBefore('/').substringBefore('\\')
        return auth.isNotEmpty() && auth != "." && auth != ".."
    }

    private fun isStrictlyLocalOrRestrictedAddressInput(trimmed: String, s: AppState): Boolean {
        if (isExplicitUncAddress(trimmed) || ADDRESS_SCHEME_REGEX.containsMatchIn(trimmed)) return false
        if (trimmed.startsWith("/") || trimmed.startsWith("~") || trimmed.startsWith("\\")) return true
        val slashNorm = trimmed.replace('\\', '/')
        val rawSegs = slashNorm.split('/').filter { it.isNotEmpty() }
        if (rawSegs.any { it == "." || it == ".." }) return true
        return s.rootLabels.values.any { label ->
            label.isNotBlank() && (
                slashNorm.equals(label, ignoreCase = true) ||
                    slashNorm.startsWith("$label/", ignoreCase = true)
                )
        }
    }

    private fun canBareInputFallbackToNetwork(trimmed: String, s: AppState, topLevelLocalExists: Boolean): Boolean {
        if (topLevelLocalExists) return false
        val firstSeg = trimmed.replace('\\', '/').substringBefore('/').trim()
        if (firstSeg.isEmpty() || firstSeg == "." || firstSeg == "..") return false
        if (firstSeg.equals("localhost", ignoreCase = true)) return true
        if (firstSeg.any { it == ':' || it == '@' || it == '[' || it == ']' }) return true
        if (!firstSeg.startsWith('.') && !firstSeg.endsWith('.') && !firstSeg.contains("..") && firstSeg.contains('.')) {
            return true
        }
        if (recentHosts.any { h ->
                h.equals(firstSeg, ignoreCase = true) ||
                    RemoteUri.splitAuthority(h, Protocol.SMB.defaultPort).first.equals(firstSeg, ignoreCase = true)
            }
        ) {
            return true
        }
        if (s.savedServers.any { sv ->
                sv.host.equals(firstSeg, ignoreCase = true) ||
                    sv.address.authority.equals(firstSeg, ignoreCase = true)
            }
        ) {
            return true
        }
        if (s.mounts.any { m ->
                RemoteUri.rootOf(m.path)?.substringAfter("://")?.let { auth ->
                    auth.equals(firstSeg, ignoreCase = true) ||
                        RemoteUri.splitAuthority(auth, Protocol.SMB.defaultPort).first.equals(firstSeg, ignoreCase = true)
                } == true
            }
        ) {
            return true
        }
        return s.network.any { e ->
            e.path.startsWith("smb://") && e.path.removePrefix("smb://").substringBefore('/').let { auth ->
                auth.isNotEmpty() && (
                    auth.equals(firstSeg, ignoreCase = true) ||
                        RemoteUri.splitAuthority(auth, Protocol.SMB.defaultPort).first.equals(firstSeg, ignoreCase = true)
                    )
            }
        }
    }

    /**
     * Submits the address bar on `Enter` / IME `Go`.
     * Navigates immediately to [suggestionPath] when highlighted, while still honoring exact existing paths
     * (such as direct file paths) when the user hasn't explicitly arrow-selected a lower suggestion.
     */
    fun submitAddressInput(rawInput: String, suggestionPath: String?, userPickedSuggestion: Boolean) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            setAddressEditing(false)
            return
        }
        val sNow = _state.value
        val rootPathsSnap = allKnownRootPaths(sNow)
        if (userPickedSuggestion && suggestionPath != null) {
            navigateValidatedFromAddress(suggestionPath, rootPathsSnap)
            return
        }
        if (suggestionPath != null) {
            val direct = resolveAddress(trimmed, sNow)
            if (direct == null || FsPath.normalize(direct) == FsPath.normalize(suggestionPath)) {
                navigateValidatedFromAddress(suggestionPath, rootPathsSnap)
                return
            }
            if (FsPath.isVirtual(direct)) {
                navigateValidatedFromAddress(direct, rootPathsSnap)
                return
            }
            viewModelScope.launch {
                val chosen = withContext(Dispatchers.IO) {
                    val directOk = isLocalTargetAllowedForAddress(direct, rootPathsSnap) &&
                        runCatching { repo.fs(direct).exists(direct) }.getOrDefault(false)
                    if (directOk) direct
                    else if (isLocalTargetAllowedForAddress(suggestionPath, rootPathsSnap)) suggestionPath
                    else null
                }
                if (chosen != null) {
                    navigate(chosen)
                } else {
                    toast("Can't open this location")
                    setAddressEditing(false)
                }
            }
            return
        }
        val explicit = resolveAddress(trimmed, sNow, allowPrimaryRelativeFallback = false)
        if (explicit != null) {
            navigateValidatedFromAddress(explicit, rootPathsSnap)
            return
        }
        if (isStrictlyLocalOrRestrictedAddressInput(trimmed, sNow)) {
            toast("Can't open this location")
            setAddressEditing(false)
            return
        }
        val relCandidate = resolveAddress(trimmed, sNow, allowPrimaryRelativeFallback = true)
        if (relCandidate != null) {
            if (!isLocalTargetAllowedForAddress(relCandidate, rootPathsSnap)) {
                toast("Can't open this location")
                setAddressEditing(false)
                return
            }
            val primaryRoot = sNow.primaryRootPath
            val firstSeg = trimmed.replace('\\', '/').substringBefore('/').trim()
            viewModelScope.launch {
                val (status, topLevelExists) = withContext(Dispatchers.IO) {
                    if (runCatching { repo.fs(relCandidate).exists(relCandidate) }.getOrDefault(false)) {
                        1 to true
                    } else {
                        val topExists = primaryRoot != null && FsPath.isSafeName(firstSeg) &&
                            runCatching { repo.fs("$primaryRoot/$firstSeg").exists("$primaryRoot/$firstSeg") }.getOrDefault(false)
                        0 to topExists
                    }
                }
                when (status) {
                    1 -> navigate(relCandidate)
                    else -> {
                        if (canBareInputFallbackToNetwork(trimmed, _state.value, topLevelExists)) {
                            if (!openAddress(trimmed)) {
                                setAddressEditing(false)
                            }
                        } else {
                            toast("Can't open this location")
                            setAddressEditing(false)
                        }
                    }
                }
            }
            return
        }
        if (isExplicitUncAddress(trimmed) || ADDRESS_SCHEME_REGEX.containsMatchIn(trimmed)) {
            if (!openAddress(trimmed)) {
                setAddressEditing(false)
            }
            return
        }
        val primaryRoot = sNow.primaryRootPath
        val firstSeg = trimmed.replace('\\', '/').substringBefore('/').trim()
        viewModelScope.launch {
            val topLevelExists = withContext(Dispatchers.IO) {
                primaryRoot != null && FsPath.isSafeName(firstSeg) &&
                    runCatching { repo.fs("$primaryRoot/$firstSeg").exists("$primaryRoot/$firstSeg") }.getOrDefault(false)
            }
            if (canBareInputFallbackToNetwork(trimmed, _state.value, topLevelExists)) {
                if (!openAddress(trimmed)) {
                    setAddressEditing(false)
                }
            } else {
                toast("Can't open this location")
                setAddressEditing(false)
            }
        }
    }

    fun submitAuth(host: String, user: String, password: String, domain: String, remember: Boolean) {
        dismissDialog()
        servers.put(host, SmbCred(user, password, domain), remember)
        disconnectKey(host)
        val root = if (host.contains("://")) host else "smb://$host"
        _tree.update { t -> t.copy(children = t.children.filterKeys { !FsPath.isWithin(root, it) }) }
        (_state.value.tabs + listOfNotNull(_state.value.secondary)).filter { FsPath.isWithin(root, it.path) }.forEach { load(it.id) }
        _tree.value.expanded.filter { FsPath.isWithin(root, it) }.forEach { ensureChildren(it, force = true) }
        refreshMounts()
    }

    fun forgetServer(host: String) {
        val root = if (host.contains("://")) host else "smb://$host"
        servers.forget(host); disconnectKey(host); recentHosts.remove(host)
        leave(root)
        refreshMounts()
    }

    /** Sends tabs showing [root] (or below) back to Network and prunes the sidebar tree. */
    private fun leave(root: String) {
        val s = _state.value
        (s.tabs + listOfNotNull(s.secondary)).filter { FsPath.isWithin(root, it.path) }.forEach { navigate(FsPath.SMB_ROOT, it.id) }
        pruneTree(root)
        _state.update { st -> st.copy(recentFolders = st.recentFolders.filter { !FsPath.isWithin(root, it) }) }
        editIndex { index, _ -> index.removedWithin(root) }
    }

    /** Eject: disconnects and hides a mount (saved servers stay available in the Connect dialog). */
    fun eject(m: Mount) {
        servers.setMounted(m.key, false); disconnectKey(m.key)
        leave(m.path)
        refreshMounts()
        toast(str(com.droid.wayfinder.R.string.toast_disconnected_label, m.label))
    }

    /** Forget: removes the mount and any remembered credentials. */
    fun forgetMount(m: Mount) {
        servers.forget(m.key); disconnectKey(m.key); recentHosts.remove(m.key)
        leave(RemoteUri.rootOf(m.path) ?: m.path)
        refreshMounts()
    }

    // ---------------------------------------------------------------- cloud accounts (Microsoft OneDrive, Dropbox)

    fun openExternalUrl(url: String) {
        if (url.isNotBlank()) emit(UiEvent.OpenExternalUrl(url))
    }

    fun showConnectOneDriveDialog(reauthAccountId: String? = null) {
        val cur = _state.value.dialog
        returnToSettingsSection = (cur as? Dialog.Settings)?.initialSection
        oneDriveAuthJob?.cancel()
        oneDriveAuthJob = null
        dropboxAuthJob?.cancel()
        dropboxAuthJob = null
        val savedClientId = reauthAccountId?.let { oneDriveStore.getAccount(it)?.clientId }
            ?.takeIf { it.isNotBlank() }
            ?: oneDriveStore.defaultClientId
        _state.update {
            it.copy(
                dialog = Dialog.ConnectOneDrive(reauthAccountId),
                oneDriveDefaultClientId = savedClientId,
                oneDriveSigningIn = false,
                oneDriveAuthError = null,
                oneDriveDeviceSession = null,
                compactSidebarOpen = false,
            )
        }
    }

    fun dismissOneDriveDialog() {
        oneDriveAuthJob?.cancel()
        oneDriveAuthJob = null
        val back = returnToSettingsSection
        returnToSettingsSection = null
        _state.update {
            it.copy(
                dialog = back?.let { sec -> Dialog.Settings(sec) },
                oneDriveSigningIn = false,
                oneDriveAuthError = null,
                oneDriveDeviceSession = null,
            )
        }
    }

    fun cancelOneDriveSignIn() {
        oneDriveAuthJob?.cancel()
        oneDriveAuthJob = null
        _state.update {
            it.copy(
                oneDriveSigningIn = false,
                oneDriveDeviceSession = null,
            )
        }
    }

    fun startOneDriveBrowserSignIn(clientId: String, aliasLabel: String) {
        val cid = clientId.trim()
        if (!OneDriveAuthManager.isValidClientId(cid)) {
            _state.update { it.copy(oneDriveAuthError = "Enter a valid Entra Application (Client) ID UUID") }
            return
        }
        oneDriveStore.defaultClientId = cid
        oneDriveAuthJob?.cancel()
        _state.update {
            it.copy(
                oneDriveDefaultClientId = cid,
                oneDriveSigningIn = true,
                oneDriveAuthError = null,
                oneDriveDeviceSession = null,
            )
        }
        oneDriveAuthJob = viewModelScope.launch {
            try {
                val account = withContext(Dispatchers.IO) {
                    oneDriveAuth.authorizeViaLoopback(
                        clientIdInput = cid,
                        aliasLabel = aliasLabel,
                        onLaunchBrowser = { url -> emit(UiEvent.OpenExternalUrl(url)) },
                    )
                }
                onOneDriveAccountConnected(account)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        oneDriveSigningIn = false,
                        oneDriveAuthError = e.message ?: "Microsoft OneDrive sign-in failed",
                    )
                }
            }
        }
    }

    fun startOneDriveDeviceCodeSignIn(clientId: String, aliasLabel: String) {
        val cid = clientId.trim()
        if (!OneDriveAuthManager.isValidClientId(cid)) {
            _state.update { it.copy(oneDriveAuthError = "Enter a valid Entra Application (Client) ID UUID") }
            return
        }
        oneDriveStore.defaultClientId = cid
        oneDriveAuthJob?.cancel()
        _state.update {
            it.copy(
                oneDriveDefaultClientId = cid,
                oneDriveSigningIn = true,
                oneDriveAuthError = null,
                oneDriveDeviceSession = null,
            )
        }
        oneDriveAuthJob = viewModelScope.launch {
            try {
                val session = withContext(Dispatchers.IO) { oneDriveAuth.startDeviceCode(cid) }
                _state.update { it.copy(oneDriveDeviceSession = session) }
                val account = withContext(Dispatchers.IO) {
                    oneDriveAuth.pollDeviceCode(
                        session = session,
                        aliasLabel = aliasLabel,
                    )
                }
                onOneDriveAccountConnected(account)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        oneDriveSigningIn = false,
                        oneDriveAuthError = e.message ?: "Microsoft OneDrive device code sign-in failed",
                    )
                }
            }
        }
    }

    private fun onOneDriveAccountConnected(account: OneDriveAccount) {
        onedrive.disconnect(account.accountId)
        returnToSettingsSection = null
        _state.update {
            it.copy(
                dialog = null,
                oneDriveSigningIn = false,
                oneDriveAuthError = null,
                oneDriveDeviceSession = null,
            )
        }
        refreshMounts()
        val matchingTabs = (_state.value.tabs + listOfNotNull(_state.value.secondary))
            .filter { FsPath.isWithin(account.rootPath, it.path) }
        if (matchingTabs.isNotEmpty()) {
            matchingTabs.forEach { load(it.id) }
        } else {
            navigate(account.rootPath)
        }
        toast(str(com.droid.wayfinder.R.string.toast_onedrive_connected, account.sidebarTitle))
    }

    fun signOutOneDrive(accountId: String) {
        val acc = oneDriveStore.getAccount(accountId)
        val rootPath = "onedrive://$accountId"
        oneDriveStore.remove(accountId)
        onedrive.disconnect(accountId)
        val fallback = roots().firstOrNull()?.path ?: FsPath.RECENTS_ROOT
        val s = _state.value
        (s.tabs + listOfNotNull(s.secondary))
            .filter { FsPath.isWithin(rootPath, it.path) }
            .forEach { navigate(fallback, it.id) }
        pruneTree(rootPath)
        _state.update { st -> st.copy(recentFolders = st.recentFolders.filter { !FsPath.isWithin(rootPath, it) }) }
        editIndex { index, _ -> index.removedWithin(rootPath) }
        refreshMounts()
        toast(str(com.droid.wayfinder.R.string.toast_onedrive_signed_out, acc?.sidebarTitle ?: accountId))
    }

    fun refreshOneDriveQuota(accountId: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                runCatching { oneDriveAuth.refreshAccountQuota(accountId) }.getOrNull()
            }
            refreshMounts()
            if (updated != null) {
                toast("${updated.sidebarTitle}: ${updated.sidebarSubtitle}")
            } else {
                toast("Couldn't refresh OneDrive storage quota")
            }
        }
    }

    fun openInOneDriveWeb(path: String) {
        viewModelScope.launch {
            val url = withContext(Dispatchers.IO) {
                runCatching { onedrive.resolveWebUrl(path) }.getOrNull()
            }
            if (!url.isNullOrBlank()) {
                emit(UiEvent.OpenExternalUrl(url))
            } else {
                toast("Couldn't resolve OneDrive web link")
            }
        }
    }

    fun showConnectDropboxDialog(reauthAccountId: String? = null) {
        val cur = _state.value.dialog
        returnToSettingsSection = (cur as? Dialog.Settings)?.initialSection
        oneDriveAuthJob?.cancel()
        oneDriveAuthJob = null
        dropboxAuthJob?.cancel()
        dropboxAuthJob = null
        val savedAppKey = reauthAccountId?.let { dropboxStore.getAccount(it)?.appKey }
            ?.takeIf { it.isNotBlank() }
            ?: dropboxStore.defaultAppKey
        _state.update {
            it.copy(
                dialog = Dialog.ConnectDropbox(reauthAccountId),
                dropboxDefaultAppKey = savedAppKey,
                dropboxSigningIn = false,
                dropboxAuthError = null,
                dropboxCodeSession = null,
                compactSidebarOpen = false,
            )
        }
    }

    fun dismissDropboxDialog() {
        dropboxAuthJob?.cancel()
        dropboxAuthJob = null
        val back = returnToSettingsSection
        returnToSettingsSection = null
        _state.update {
            it.copy(
                dialog = back?.let { sec -> Dialog.Settings(sec) },
                dropboxSigningIn = false,
                dropboxAuthError = null,
                dropboxCodeSession = null,
            )
        }
    }

    fun cancelDropboxSignIn() {
        dropboxAuthJob?.cancel()
        dropboxAuthJob = null
        _state.update {
            it.copy(
                dropboxSigningIn = false,
            )
        }
    }

    fun startDropboxBrowserSignIn(appKey: String, aliasLabel: String) {
        val key = appKey.trim()
        if (!DropboxAuthManager.isValidAppKey(key)) {
            _state.update { it.copy(dropboxAuthError = "Enter a valid Dropbox App Key") }
            return
        }
        dropboxStore.defaultAppKey = key
        dropboxAuthJob?.cancel()
        _state.update {
            it.copy(
                dropboxDefaultAppKey = key,
                dropboxSigningIn = true,
                dropboxAuthError = null,
                dropboxCodeSession = null,
            )
        }
        dropboxAuthJob = viewModelScope.launch {
            try {
                val account = withContext(Dispatchers.IO) {
                    dropboxAuth.authorizeViaRedirect(
                        appKeyInput = key,
                        aliasLabel = aliasLabel,
                        onLaunchBrowser = { url -> emit(UiEvent.OpenExternalUrl(url)) },
                    )
                }
                onDropboxAccountConnected(account)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        dropboxSigningIn = false,
                        dropboxAuthError = e.message ?: "Dropbox sign-in failed",
                    )
                }
            }
        }
    }

    fun startDropboxCodePasteSession(appKey: String) {
        val key = appKey.trim()
        if (!DropboxAuthManager.isValidAppKey(key)) {
            _state.update { it.copy(dropboxAuthError = "Enter a valid Dropbox App Key") }
            return
        }
        try {
            val session = dropboxAuth.startCodePasteSession(key)
            _state.update {
                it.copy(
                    dropboxDefaultAppKey = key,
                    dropboxAuthError = null,
                    dropboxCodeSession = session,
                )
            }
            emit(UiEvent.OpenExternalUrl(session.authorizeUrl))
        } catch (e: Exception) {
            _state.update {
                it.copy(dropboxAuthError = e.message ?: "Couldn't start Dropbox sign-in")
            }
        }
    }

    fun completeDropboxCodePasteSignIn(pastedCode: String, aliasLabel: String) {
        val session = _state.value.dropboxCodeSession
        if (session == null) {
            _state.update { it.copy(dropboxAuthError = "Please request a Dropbox sign-in code first") }
            return
        }
        val code = pastedCode.trim()
        if (!DropboxAuthManager.isValidAuthorizationCode(code)) {
            _state.update { it.copy(dropboxAuthError = "Paste the valid authorization code shown by Dropbox") }
            return
        }
        dropboxAuthJob?.cancel()
        _state.update {
            it.copy(
                dropboxSigningIn = true,
                dropboxAuthError = null,
            )
        }
        dropboxAuthJob = viewModelScope.launch {
            try {
                val account = dropboxAuth.completeCodePasteSignIn(
                    session = session,
                    pastedCode = code,
                    aliasLabel = aliasLabel,
                )
                onDropboxAccountConnected(account)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(
                        dropboxSigningIn = false,
                        dropboxAuthError = e.message ?: "Dropbox code verification failed",
                    )
                }
            }
        }
    }

    private fun onDropboxAccountConnected(account: DropboxAccount) {
        dropbox.disconnect(account.accountId)
        returnToSettingsSection = null
        _state.update {
            it.copy(
                dialog = null,
                dropboxSigningIn = false,
                dropboxAuthError = null,
                dropboxCodeSession = null,
            )
        }
        refreshMounts()
        val matchingTabs = (_state.value.tabs + listOfNotNull(_state.value.secondary))
            .filter { FsPath.isWithin(account.rootPath, it.path) }
        if (matchingTabs.isNotEmpty()) {
            matchingTabs.forEach { load(it.id) }
        } else {
            navigate(account.rootPath)
        }
        toast(str(com.droid.wayfinder.R.string.toast_dropbox_connected, account.sidebarTitle))
    }

    fun signOutDropbox(accountId: String) {
        val acc = dropboxStore.getAccount(accountId)
        val rootPath = "dropbox://$accountId"
        dropboxStore.remove(accountId)
        dropbox.disconnect(accountId)
        val fallback = roots().firstOrNull()?.path ?: FsPath.RECENTS_ROOT
        val s = _state.value
        (s.tabs + listOfNotNull(s.secondary))
            .filter { FsPath.isWithin(rootPath, it.path) }
            .forEach { navigate(fallback, it.id) }
        pruneTree(rootPath)
        _state.update { st -> st.copy(recentFolders = st.recentFolders.filter { !FsPath.isWithin(rootPath, it) }) }
        editIndex { index, _ -> index.removedWithin(rootPath) }
        refreshMounts()
        toast(str(com.droid.wayfinder.R.string.toast_dropbox_signed_out, acc?.sidebarTitle ?: accountId))
    }

    fun refreshDropboxQuota(accountId: String) {
        viewModelScope.launch {
            val updated = withContext(Dispatchers.IO) {
                runCatching { dropboxAuth.refreshAccountQuota(accountId) }.getOrNull()
            }
            refreshMounts()
            if (updated != null) {
                toast("${updated.sidebarTitle}: ${updated.sidebarSubtitle}")
            } else {
                toast("Couldn't refresh Dropbox storage quota")
            }
        }
    }

    fun openInDropboxWeb(path: String) {
        viewModelScope.launch {
            val url = withContext(Dispatchers.IO) {
                runCatching { dropbox.resolveWebUrl(path) }.getOrNull()
            }
            if (!url.isNullOrBlank()) {
                emit(UiEvent.OpenExternalUrl(url))
            } else {
                toast("Couldn't resolve Dropbox web link")
            }
        }
    }
}

internal fun sanitizeImportedFileName(raw: String?, fallback: String = "imported-file"): String {
    if (raw.isNullOrBlank()) return fallback
    val leaf = raw.replace('\\', '/').trim().trimEnd('/').substringAfterLast('/')
    val cleaned = buildString(leaf.length) {
        for (ch in leaf) {
            if (ch == '/' || ch == '\\' || ch < ' ' || ch == '\u007f') append('_') else append(ch)
        }
    }.trim()
    if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") return fallback
    if (cleaned.toByteArray(Charsets.UTF_8).size <= FsPath.MAX_NAME_BYTES) return cleaned
    val dot = cleaned.lastIndexOf('.')
    val ext = if (dot > 0 && cleaned.length - dot <= 16) cleaned.substring(dot) else ""
    val maxBaseBytes = (FsPath.MAX_NAME_BYTES - ext.toByteArray(Charsets.UTF_8).size).coerceAtLeast(16)
    val base = buildString {
        var bytes = 0
        for (ch in if (ext.isEmpty()) cleaned else cleaned.substring(0, dot)) {
            val chBytes = ch.toString().toByteArray(Charsets.UTF_8).size
            if (bytes + chBytes > maxBaseBytes) break
            append(ch)
            bytes += chBytes
        }
    }.trim().ifEmpty { fallback }
    return (base + ext).takeIf { FsPath.nameError(it) == null } ?: fallback
}

// ── Search ──
private const val MAX_SEARCHABLE_TEXT_BYTES = 64L * 1024L
private const val MAX_SNIPPET_READ_BYTES = 8192

/**
 * True when [entry] matches the folded search query [foldedNeedle] by name (substring or all words),
 * by its subtitle, or by the first bytes of a small local text or code file.
 */
private fun matchesSearchQuery(entry: FileEntry, foldedNeedle: String): Boolean {
    if (foldedNeedle.isBlank()) return true
    val foldedName = foldForSearch(entry.name)
    if (foldedName.contains(foldedNeedle)) return true

    val foldedSubtitle = entry.subtitle?.let { foldForSearch(it) }.orEmpty()
    if (foldedSubtitle.isNotEmpty() && foldedSubtitle.contains(foldedNeedle)) return true

    val tokens = foldedNeedle.split(' ').filter { it.isNotEmpty() }
    val combinedMeta = if (foldedSubtitle.isEmpty()) foldedName else "$foldedName $foldedSubtitle"
    if (tokens.size > 1 && tokens.all { combinedMeta.contains(it) }) return true

    if (!entry.isDir && !entry.isLink && FsPath.isLocalFile(entry.path) &&
        entry.size in 1..MAX_SEARCHABLE_TEXT_BYTES &&
        (entry.kind == FileKind.Text || entry.kind == FileKind.Code)
    ) {
        val snippet = runCatching {
            File(entry.path).inputStream().use { inp ->
                val buf = ByteArray(MAX_SNIPPET_READ_BYTES)
                val n = inp.read(buf).coerceAtLeast(0)
                if (n <= 0) null else String(buf, 0, n, Charsets.UTF_8)
            }
        }.getOrNull()
        if (!snippet.isNullOrBlank()) {
            val foldedSnippet = foldForSearch(snippet)
            if (foldedSnippet.contains(foldedNeedle)) return true
            val fullHaystack = "$combinedMeta $foldedSnippet"
            if (tokens.size > 1 && tokens.all { fullHaystack.contains(it) }) return true
        }
    }
    return false
}
