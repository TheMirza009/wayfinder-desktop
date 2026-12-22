// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.ui.dialogs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Contrast
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.ViewHeadline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import com.droid.wayfinder.data.browse.AnimationKind
import com.droid.wayfinder.data.settings.MatugenPalette
import com.droid.wayfinder.data.browse.MotionStyle
import com.droid.wayfinder.data.browse.UiPrefs
import com.droid.wayfinder.platform.kdt.KdtMode
import com.droid.wayfinder.platform.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog as ComposeDialog
import androidx.compose.ui.window.DialogProperties
import com.droid.wayfinder.R
import com.droid.wayfinder.data.browse.SettingsSection
import com.droid.wayfinder.data.browse.SidebarModule
import com.droid.wayfinder.data.browse.SortKey
import com.droid.wayfinder.data.browse.ThemeMode
import com.droid.wayfinder.data.browse.headerLabel
import com.droid.wayfinder.data.settings.normalizeColumnOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import com.droid.wayfinder.ui.ActionTooltip
import com.droid.wayfinder.ui.LocalUiPrefs
import com.droid.wayfinder.ui.SharedUi
import com.droid.wayfinder.ui.VerticalScrollbar
import com.droid.wayfinder.ui.browser.AppState
import com.droid.wayfinder.ui.browser.BrowserViewModel
import com.droid.wayfinder.ui.browser.Dialog
import com.droid.wayfinder.ui.browser.label
import com.droid.wayfinder.ui.chrome.BetaBadge
import com.droid.wayfinder.ui.icuStringResource
import com.droid.wayfinder.ui.list.DropboxIcon
import com.droid.wayfinder.ui.list.OneDriveIcon
import com.droid.wayfinder.ui.list.tint
import com.droid.wayfinder.ui.browser.focusRing
import com.droid.wayfinder.ui.list.icon

private const val PRIVACY_POLICY_URL = "https://parijat-star.github.io/wayfinder/privacy.html"

@Composable
private fun SettingsSection.label(): String = when (this) {
    SettingsSection.Integrations -> stringResource(R.string.settings_section_integrations)
    SettingsSection.Appearance -> stringResource(R.string.settings_section_appearance)
    SettingsSection.FilesAndView -> stringResource(R.string.settings_section_files_view)
    SettingsSection.Performance -> stringResource(R.string.settings_section_performance)
    SettingsSection.SystemAndAbout -> stringResource(R.string.settings_section_system_about)
}

private fun SettingsSection.icon(): ImageVector = when (this) {
    SettingsSection.Integrations -> Icons.Outlined.Extension
    SettingsSection.Appearance -> Icons.Outlined.Contrast
    SettingsSection.FilesAndView -> Icons.Outlined.ViewHeadline
    SettingsSection.Performance -> Icons.Outlined.Speed
    SettingsSection.SystemAndAbout -> Icons.Outlined.Info
}

@Composable
fun SettingsDialog(
    vm: BrowserViewModel,
    s: AppState,
    initialSection: SettingsSection = SettingsSection.Integrations,
) {
    val cs = MaterialTheme.colorScheme
    val activeSection = (s.dialog as? Dialog.Settings)?.initialSection ?: initialSection

    ComposeDialog(
        onDismissRequest = vm::closeSettings,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
        ),
    ) {
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
        ) {
            val isTwoPane = maxWidth >= 720.dp
            val scrollState = rememberScrollState(0)
            LaunchedEffect(activeSection) {
                scrollState.scrollTo(0)
            }

            if (isTwoPane) {
                Surface(
                    modifier = Modifier
                        .padding(24.dp)
                        .widthIn(max = 840.dp)
                        .fillMaxWidth(0.92f)
                        .heightIn(min = 460.dp, max = 660.dp),
                    shape = RoundedCornerShape(24.dp),
                    color = cs.surface,
                    tonalElevation = 3.dp,
                    border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
                ) {
                    Row(Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .width(264.dp)
                                .fillMaxHeight()
                                .background(cs.surfaceContainerLow)
                                .padding(horizontal = 12.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.settings_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = cs.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                            SettingsSection.entries.forEach { section ->
                                val selected = section == activeSection
                                val itemShape = RoundedCornerShape(16.dp)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .focusRing(itemShape)
                                        .clip(itemShape)
                                        .background(if (selected) cs.secondaryContainer else Color.Transparent)
                                        .selectable(
                                            selected = selected,
                                            role = Role.Tab,
                                            onClick = { vm.updateSettingsSection(section) },
                                        )
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        section.icon(),
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                        tint = if (selected) cs.onSecondaryContainer else cs.onSurfaceVariant,
                                    )
                                    // Wraps rather than cutting the name off: "Sidebar & Integrations" is the longest.
                                    Text(
                                        text = section.label(),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) cs.onSecondaryContainer else cs.onSurface,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        VerticalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 24.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = activeSection.label(),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = cs.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                ActionTooltip(stringResource(R.string.action_close)) {
                                    IconButton(
                                        onClick = vm::closeSettings,
                                        modifier = Modifier.size(48.dp).focusRing(CircleShape),
                                    ) {
                                        Icon(Icons.Outlined.Close, stringResource(R.string.action_close))
                                    }
                                }
                            }
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(scrollState)
                                        .padding(horizontal = 24.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    SettingsSectionBody(vm, s, activeSection)
                                    Spacer(Modifier.height(8.dp))
                                }
                                VerticalScrollbar(scrollState, Modifier.align(Alignment.CenterEnd), tag = "settingsTwoPane")
                            }
                        }
                    }
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = cs.surface,
                ) {
                    Column(Modifier.fillMaxSize().systemBarsPadding()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ActionTooltip(stringResource(R.string.action_close)) {
                                IconButton(
                                    onClick = vm::closeSettings,
                                    modifier = Modifier.size(48.dp).focusRing(CircleShape),
                                ) {
                                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_close))
                                }
                            }
                            Text(
                                text = stringResource(R.string.settings_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = cs.onSurface,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SettingsSection.entries.forEach { section ->
                                FilterChip(
                                    selected = section == activeSection,
                                    onClick = { vm.updateSettingsSection(section) },
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
                                    leadingIcon = { Icon(section.icon(), null, Modifier.size(16.dp)) },
                                    label = { Text(section.label(), maxLines = 1) },
                                )
                            }
                        }
                        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.5f))
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(scrollState)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                SettingsSectionBody(vm, s, activeSection)
                                Spacer(Modifier.height(16.dp))
                            }
                            VerticalScrollbar(scrollState, Modifier.align(Alignment.CenterEnd), tag = "settingsCompact")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionBody(
    vm: BrowserViewModel,
    s: AppState,
    section: SettingsSection,
) {
    when (section) {
        SettingsSection.Integrations -> IntegrationsSettingsContent(vm, s)
        SettingsSection.Appearance -> AppearanceSettingsContent(vm, s)
        SettingsSection.FilesAndView -> FilesAndViewSettingsContent(vm, s)
        SettingsSection.Performance -> PerformanceSettingsContent()
        SettingsSection.SystemAndAbout -> SystemAndAboutSettingsContent(vm, s)
    }
}

@Composable
private fun SettingsCard(
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainerLow,
        border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (title != null) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = cs.primary)
                    if (subtitle != null) {
                        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                    }
                }
            }
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String? = null,
    badge: String? = null,
    checked: Boolean,
    leading: (@Composable () -> Unit)? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val rowShape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .focusRing(rowShape)
            .clip(rowShape)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (leading != null) {
            Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                leading()
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = cs.onSurface,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (badge != null) {
                    BetaBadge(badge)
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntegrationsSettingsContent(vm: BrowserViewModel, s: AppState) {
    val cs = MaterialTheme.colorScheme
    val vis = s.sidebarVisibility
    val btnMod = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)

    Text(
        text = "Choose which cloud accounts, devices, and sections appear in the sidebar. Hiding a section keeps saved sign-ins and mounts intact.",
        style = MaterialTheme.typography.bodySmall,
        color = cs.onSurfaceVariant,
    )

    // 1. Microsoft OneDrive
    SettingsCard {
        val oneDriveSub = when (val count = s.oneDriveAccounts.size) {
            0 -> stringResource(R.string.onedrive_sign_in_subtitle)
            1 -> "1 account connected"
            else -> "$count accounts connected"
        }
        SettingsToggleRow(
            title = stringResource(R.string.onedrive_section),
            subtitle = oneDriveSub,
            checked = vis.oneDrive,
            leading = { OneDriveIcon(Modifier.size(22.dp)) },
            onCheckedChange = { vm.setSidebarModuleVisible(SidebarModule.OneDrive, it) },
        )
        s.oneDriveAccounts.forEach { acc ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(acc.sidebarTitle, style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
                    Text(acc.sidebarSubtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                TextButton(
                    onClick = { vm.signOutOneDrive(acc.accountId) },
                    modifier = btnMod,
                ) {
                    Text(stringResource(R.string.onedrive_action_sign_out))
                }
            }
        }
        FlowRow(
            modifier = Modifier.padding(start = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedButton(
                onClick = { vm.showConnectOneDriveDialog() },
                modifier = btnMod,
            ) {
                Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
                Text(stringResource(R.string.palette_connect_onedrive), Modifier.padding(start = 6.dp))
            }
        }
    }

    // 2. Dropbox (Beta)
    SettingsCard {
        val dropboxSub = when (val count = s.dropboxAccounts.size) {
            0 -> stringResource(R.string.dropbox_sign_in_subtitle)
            1 -> "1 account connected"
            else -> "$count accounts connected"
        }
        SettingsToggleRow(
            title = stringResource(R.string.dropbox_section),
            subtitle = dropboxSub,
            badge = stringResource(R.string.badge_beta),
            checked = vis.dropbox,
            leading = { DropboxIcon(Modifier.size(22.dp)) },
            onCheckedChange = { vm.setSidebarModuleVisible(SidebarModule.Dropbox, it) },
        )
        s.dropboxAccounts.forEach { acc ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 36.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(acc.sidebarTitle, style = MaterialTheme.typography.bodyMedium, color = cs.onSurface)
                    Text(acc.sidebarSubtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                }
                TextButton(
                    onClick = { vm.signOutDropbox(acc.accountId) },
                    modifier = btnMod,
                ) {
                    Text(stringResource(R.string.dropbox_action_sign_out))
                }
            }
        }
        FlowRow(
            modifier = Modifier.padding(start = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedButton(
                onClick = { vm.showConnectDropboxDialog() },
                modifier = btnMod,
            ) {
                Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
                Text(stringResource(R.string.palette_connect_dropbox), Modifier.padding(start = 6.dp))
            }
        }
    }

    // 3. Network & Cloud (SMB / SFTP / WebDAV / FTP)
    SettingsCard {
        val serverCountText = when (val count = s.savedServers.size) {
            1 -> "1 saved server"
            else -> "$count saved servers"
        }
        val netSub = if (vis.networkAndCloud) {
            "SMB, WebDAV & FTP · $serverCountText"
        } else {
            "Hidden · Background LAN discovery paused ($serverCountText)"
        }
        SettingsToggleRow(
            title = stringResource(R.string.network_and_cloud_section),
            subtitle = netSub,
            checked = vis.networkAndCloud,
            leading = { Icon(Icons.Outlined.Dns, null, Modifier.size(22.dp), tint = cs.onSurfaceVariant) },
            onCheckedChange = { vm.setSidebarModuleVisible(SidebarModule.NetworkAndCloud, it) },
        )
        FlowRow(
            modifier = Modifier.padding(start = 36.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            OutlinedButton(onClick = { vm.showConnectDialog() }, modifier = btnMod) {
                Icon(Icons.Outlined.Add, null, Modifier.size(16.dp))
                Text(stringResource(R.string.palette_connect_server), Modifier.padding(start = 6.dp))
            }
        }
    }

    // 4. Color tags
    SettingsCard {
        SettingsToggleRow(
            title = stringResource(R.string.color_tags_section),
            subtitle = icuStringResource(R.string.item_count_plural, s.marks.tags.size),
            checked = vis.colorTags,
            leading = { Icon(Icons.AutoMirrored.Outlined.Label, null, Modifier.size(22.dp), tint = cs.onSurfaceVariant) },
            onCheckedChange = { vm.setSidebarModuleVisible(SidebarModule.ColorTags, it) },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppearanceSettingsContent(
    vm: BrowserViewModel,
    s: AppState,
) {
    val cs = MaterialTheme.colorScheme
    val btnMod = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
    val uiPrefs = LocalUiPrefs.current
    val matugen by SharedUi.matugen.collectAsState()

    SettingsCard(
        title = "Theme",
        subtitle = "Choose light, dark, or match the system theme across all Wayfinder windows.",
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ThemeMode.entries.forEach { mode ->
                FilterChip(
                    selected = s.theme == mode,
                    onClick = { vm.setThemeMode(mode) },
                    modifier = btnMod,
                    label = { Text(mode.label) },
                )
            }
        }
    }

    // COLORS
    SettingsCard(
        title = "Colors",
        subtitle = "Default uses Wayfinder's own palette. System colors follow your wallpaper through Matugen.",
    ) {
        SettingsToggleRow(
            title = "Use system colors (Matugen)",
            subtitle = when {
                !uiPrefs.matugenColors -> "Off: Wayfinder's default colors."
                matugen != null -> "On: colors change when Matugen regenerates them."
                else -> "Matugen colors not found yet: follow the two steps below."
            },
            checked = uiPrefs.matugenColors,
            onCheckedChange = { on -> SharedUi.updateUiPrefs { it.copy(matugenColors = on) } },
        )
        if (uiPrefs.matugenColors && matugen == null) {
            val snippet = remember { MatugenPalette.configSnippet() }
            Text("1. Add this to ~/.config/matugen/config.toml:", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            Surface(shape = RoundedCornerShape(8.dp), color = cs.surfaceContainerHighest, modifier = Modifier.fillMaxWidth()) {
                Text(
                    snippet,
                    Modifier.padding(10.dp),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    color = cs.onSurface,
                )
            }
            Text("2. Run Matugen again, or change your wallpaper.", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            OutlinedButton(onClick = { vm.copyValue(snippet, "Matugen setup") }, modifier = btnMod) { Text("Copy setup") }
        }
    }

    SettingsCard(
        title = "Interface zoom (${(s.zoom * 100).roundToInt()}%)",
        subtitle = "Scale text, icons, and rows across the browser (70%–160%).",
    ) {
        Slider(
            value = s.zoom,
            onValueChange = { vm.setZoom(it) },
            valueRange = 0.7f..1.6f,
            steps = 17,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .semantics { contentDescription = "Interface zoom" },
        )
        val zoomOutDesc = stringResource(R.string.palette_zoom_out)
        val zoomInDesc = stringResource(R.string.palette_zoom_in)
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ActionTooltip(zoomOutDesc) {
                OutlinedIconButton(
                    onClick = { vm.zoomBy(-1) },
                    modifier = Modifier.size(48.dp).focusRing(CircleShape),
                    enabled = s.zoom > 0.71f,
                ) {
                    Icon(Icons.Outlined.Remove, zoomOutDesc, Modifier.size(18.dp))
                }
            }
            OutlinedButton(
                onClick = { vm.zoomBy(0) },
                modifier = btnMod.weight(1f, fill = false),
                enabled = s.zoom != 1f,
            ) {
                Text("Reset (100%)", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            ActionTooltip(zoomInDesc) {
                OutlinedIconButton(
                    onClick = { vm.zoomBy(1) },
                    modifier = Modifier.size(48.dp).focusRing(CircleShape),
                    enabled = s.zoom < 1.59f,
                ) {
                    Icon(Icons.Outlined.Add, zoomInDesc, Modifier.size(18.dp))
                }
            }
        }
    }

    SettingsCard(title = "Status bars") {
        SettingsToggleRow(
            title = stringResource(R.string.menu_status_bar),
            subtitle = stringResource(R.string.palette_app_status_bar_desc),
            checked = s.statusBarVisible,
            onCheckedChange = { if (s.statusBarVisible != it) vm.toggleStatusBar() },
        )
    }
}

@Composable
private fun FilesAndViewSettingsContent(vm: BrowserViewModel, s: AppState) {
    val cs = MaterialTheme.colorScheme
    val btnMod = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)

    SettingsCard(title = "Browsing") {
        SettingsToggleRow(
            title = "Show hidden files",
            subtitle = "Display dotfiles and folders starting with '.'",
            checked = s.showHidden,
            onCheckedChange = { if (s.showHidden != it) vm.toggleHidden() },
        )
        SettingsToggleRow(
            title = "Repeat a letter to step through matches",
            subtitle = "Typing S, then S again, jumps to the next file starting with S (like Windows Explorer and Dolphin). " +
                "Typing several different letters still finds the name that starts with all of them.",
            checked = LocalUiPrefs.current.typeAheadCycle,
            onCheckedChange = { on -> SharedUi.updateUiPrefs { it.copy(typeAheadCycle = on) } },
        )
    }

    val uiPrefs = LocalUiPrefs.current
    SettingsCard(title = "Context menu options") {
        SettingsToggleRow(
            title = "Show “Open Terminal here”",
            subtitle = "Adds it to the right-click menu of empty folder space and folders",
            checked = uiPrefs.openTerminalHere,
            onCheckedChange = { on -> SharedUi.updateUiPrefs { it.copy(openTerminalHere = on) } },
        )
        SettingsToggleRow(
            title = stringResource(R.string.setting_create_new_submenu),
            subtitle = stringResource(R.string.setting_create_new_submenu_desc),
            checked = uiPrefs.createNewAsSubmenu,
            onCheckedChange = { on -> SharedUi.updateUiPrefs { it.copy(createNewAsSubmenu = on) } },
        )
    }

    // MOUSE WHEEL
    SettingsCard(
        title = "Mouse wheel (${uiPrefs.wheelRows} rows per notch)",
        subtitle = "How far one wheel notch scrolls lists and the sidebar. Dolphin and KDE use 3.",
    ) {
        Slider(
            value = uiPrefs.wheelRows.toFloat(),
            onValueChange = { v -> SharedUi.updateUiPrefs { it.copy(wheelRows = v.roundToInt()) } },
            valueRange = UiPrefs.WHEEL_ROWS.first.toFloat()..UiPrefs.WHEEL_ROWS.last.toFloat(),
            steps = UiPrefs.WHEEL_ROWS.last - UiPrefs.WHEEL_ROWS.first - 1,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .semantics { contentDescription = "Mouse wheel rows per notch" },
        )
        OutlinedButton(
            onClick = { SharedUi.updateUiPrefs { it.copy(wheelRows = UiPrefs.DEFAULT_WHEEL_ROWS) } },
            modifier = btnMod,
            enabled = uiPrefs.wheelRows != UiPrefs.DEFAULT_WHEEL_ROWS,
        ) {
            Text("Reset (3, like Dolphin)")
        }
    }

    SettingsCard(
        title = "Grid thumbnail size (${s.gridSize.roundToInt()} dp)",
        subtitle = "Adjust tile size used in Grid view (80–280 dp).",
    ) {
        Slider(
            value = s.gridSize,
            onValueChange = { vm.setGridSize(it) },
            valueRange = 80f..280f,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .semantics { contentDescription = "Grid thumbnail size" },
        )
        OutlinedButton(
            onClick = { vm.setGridSize(128f) },
            modifier = btnMod,
            enabled = s.gridSize.roundToInt() != 128,
        ) {
            Text("Reset (128 dp)")
        }
    }

    val orderedColumns = remember(s.columnOrder) { normalizeColumnOrder(s.columnOrder) }
    SettingsCard(
        title = "Details view columns",
        subtitle = "Toggle visible metadata columns and change their left-to-right display order.",
    ) {
        orderedColumns.forEachIndexed { idx, col ->
            val colTitle = when (col) {
                SortKey.Modified -> stringResource(R.string.menu_modified_column)
                SortKey.Type -> stringResource(R.string.menu_type_column)
                SortKey.Size -> stringResource(R.string.menu_size_column)
                SortKey.Tags -> stringResource(R.string.menu_tags_column)
                SortKey.Permissions -> stringResource(R.string.menu_perms_column)
                SortKey.Name -> col.headerLabel
            }
            if (idx > 0) {
                HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.35f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    SettingsToggleRow(
                        title = colTitle,
                        checked = s.isColumnVisible(col),
                        onCheckedChange = { vm.setColumnVisible(col, it) },
                    )
                }
                val moveUpDesc = stringResource(R.string.action_move_column_up, col.headerLabel)
                val moveDownDesc = stringResource(R.string.action_move_column_down, col.headerLabel)
                ActionTooltip(moveUpDesc) {
                    IconButton(
                        onClick = { vm.moveColumn(col, -1, scope = orderedColumns) },
                        enabled = idx > 0,
                        modifier = Modifier.size(48.dp).focusRing(CircleShape),
                    ) {
                        Icon(Icons.Outlined.KeyboardArrowUp, moveUpDesc)
                    }
                }
                ActionTooltip(moveDownDesc) {
                    IconButton(
                        onClick = { vm.moveColumn(col, 1, scope = orderedColumns) },
                        enabled = idx < orderedColumns.lastIndex,
                        modifier = Modifier.size(48.dp).focusRing(CircleShape),
                    ) {
                        Icon(Icons.Outlined.KeyboardArrowDown, moveDownDesc)
                    }
                }
            }
        }
        OutlinedButton(
            onClick = { vm.resetColumns() },
            modifier = btnMod,
        ) {
            Text(stringResource(R.string.action_reset_columns))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PerformanceSettingsContent() {
    val cs = MaterialTheme.colorScheme
    val btnMod = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
    val uiPrefs = LocalUiPrefs.current
    var showAnimationKinds by rememberSaveable { mutableStateOf(false) }

    // ANIMATIONS
    SettingsCard(title = "Animations") {
        SettingsToggleRow(
            title = "Animations",
            subtitle = "Turn off for a faster interface without motion.",
            checked = uiPrefs.animations,
            onCheckedChange = { on -> SharedUi.updateUiPrefs { it.copy(animations = on) } },
        )
        if (uiPrefs.animations) {
            // EXPANDING TILE: CHOOSE ANIMATIONS
            val chevronTurn = animateFloatAsState(
                if (showAnimationKinds) 180f else 0f,
                MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "chooseAnimations",
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .focusRing(RoundedCornerShape(12.dp))
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button) { showAnimationKinds = !showAnimationKinds }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Choose animations", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
                Icon(Icons.Outlined.KeyboardArrowDown, null, Modifier.graphicsLayer { rotationZ = chevronTurn.value })
            }
            AnimatedVisibility(
                visible = showAnimationKinds,
                enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()),
                exit = shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                Column {
                    // MOTION STYLE (was its own card in Appearance; shown only while animations are on, so always enabled)
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("Motion style", style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
                        Text(
                            "Expressive is springier, with a little overshoot. Standard is the calmer Material You motion.",
                            style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            MotionStyle.entries.forEach { style ->
                                FilterChip(
                                    selected = uiPrefs.motionStyle == style,
                                    onClick = { SharedUi.updateUiPrefs { it.copy(motionStyle = style) } },
                                    modifier = btnMod,
                                    label = { Text(style.label) },
                                )
                            }
                        }
                    }
                    // ONE SWITCH PER ANIMATION
                    AnimationKind.entries.forEach { kind ->
                        SettingsToggleRow(
                            title = kind.label,
                            subtitle = kind.description,
                            checked = kind !in uiPrefs.animationsOff,
                            onCheckedChange = { on -> SharedUi.updateUiPrefs { it.withAnimation(kind, on) } },
                        )
                    }
                }
            }
        }
    }

    // MEMORY
    SettingsCard(title = "Memory") {
        SettingsToggleRow(
            title = "Lower memory mode",
            subtitle = "Draws on the CPU instead of the graphics card and keeps fewer thumbnails in memory. Uses about 120 MB less; " +
                "scrolling can be less smooth on slower computers." +
                if (uiPrefs.lowMemory != SharedUi.lowMemoryAtStart) " Restart Wayfinder to apply." else "",
            checked = uiPrefs.lowMemory,
            onCheckedChange = { on -> SharedUi.updateUiPrefs { it.copy(lowMemory = on) } },
        )
    }

    // WINDOW
    if (!System.getenv("WAYLAND_DISPLAY").isNullOrEmpty()) {
        // What the next start will use, to say when a restart is needed.
        val nextStartUsesKdt = KdtMode.decide(
            System.getProperty("wayfinder.backend"), uiPrefs.nativeWayland, uiPrefs.lowMemory,
            System.getenv("WAYLAND_DISPLAY"), System.getProperty("os.arch"),
        )
        SettingsCard(title = "Window") {
            SettingsToggleRow(
                title = "Native Wayland window",
                subtitle = "Lets you drag files between Wayfinder and other apps on Hyprland and other Wayland desktops. " +
                    "Not used in Lower memory mode." +
                    if (nextStartUsesKdt != KdtMode.active) " Restart Wayfinder to apply." else "",
                checked = uiPrefs.nativeWayland,
                onCheckedChange = { on -> SharedUi.updateUiPrefs { it.copy(nativeWayland = on) } },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SystemAndAboutSettingsContent(vm: BrowserViewModel, s: AppState) {
    val cs = MaterialTheme.colorScheme
    val btnMod = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
    var showLicenses by rememberSaveable { mutableStateOf(false) }

    // Set by the jpackage launcher; absent under `gradlew run`.
    val versionName = remember { System.getProperty("jpackage.app-version")?.takeIf { it.isNotBlank() } }
    val noticesText by produceState<String?>(initialValue = null, key1 = showLicenses) {
        if (showLicenses && value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(Thread.currentThread().contextClassLoader.getResourceAsStream("THIRD_PARTY_NOTICES.md")).bufferedReader().use { it.readText() }
                }.getOrDefault("Open-source notices unavailable.")
            }
        }
    }

    SettingsCard(title = "System & prompts") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { vm.showDialog(Dialog.Shortcuts) },
                modifier = btnMod,
            ) {
                Icon(Icons.Outlined.Keyboard, null, Modifier.size(16.dp))
                Text("Keyboard shortcuts", Modifier.padding(start = 6.dp))
            }
        }
    }

    SettingsCard(title = "Benchmark", subtitle = "Measure how smoothly Wayfinder scrolls and responds on this computer.") {
        // BENCHMARK TILE
        val tileShape = RoundedCornerShape(12.dp)
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .focusRing(tileShape)
                .clip(tileShape)
                .background(cs.surfaceContainerHighest)
                .clickable(role = Role.Button, enabled = s.benchmark == null, onClick = vm::startBenchmark)
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Outlined.Speed, null, Modifier.size(24.dp), tint = cs.primary)
            Column(Modifier.weight(1f)) {
                Text("Run benchmark", style = MaterialTheme.typography.bodyLarge, color = cs.onSurface)
                Text(
                    "Takes about 30 seconds. Scrolls a temporary folder of 3,000 files and times common work; nothing of yours is touched.",
                    style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                )
            }
        }
    }

    SettingsCard(title = "About Wayfinder") {
        if (versionName != null) {
            Text("Version $versionName", style = MaterialTheme.typography.titleSmall, color = cs.primary)
        }
        Text(
            text = "Desktop-class file manager for Linux with multi-tab browsing, dual-pane transfers, archive support, and cloud / LAN storage.",
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurface,
        )
        Text(
            text = "Linux desktop port by themirza009.",
            style = MaterialTheme.typography.bodyMedium,
            color = cs.onSurface,
        )
        Text(
            text = "Copyright 2026 The Wayfinder Authors. Licensed under the Apache License, Version 2.0.",
            style = MaterialTheme.typography.bodySmall,
            color = cs.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(
                onClick = { vm.openExternalUrl(PRIVACY_POLICY_URL) },
                modifier = btnMod,
            ) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, Modifier.size(16.dp))
                Text("Privacy policy", Modifier.padding(start = 6.dp))
            }
            OutlinedButton(
                onClick = { showLicenses = !showLicenses },
                modifier = btnMod,
            ) {
                Text(if (showLicenses) "Hide open-source licenses" else "Open-source licenses")
            }
        }
        if (showLicenses) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = cs.surface,
                border = BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.5f)),
            ) {
                SelectionContainer {
                    Text(
                        text = noticesText ?: "Loading notices…",
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = cs.onSurface,
                    )
                }
            }
        }
    }
}
