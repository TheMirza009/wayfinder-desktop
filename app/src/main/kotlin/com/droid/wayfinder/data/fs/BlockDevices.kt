// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.fs

import org.json.JSONObject
import com.droid.wayfinder.data.browse.formatSize

/** A partition (or a whole disk) holding a file system that a user may want to open. */
data class BlockDevice(
    /** Device node, such as `/dev/nvme0n1p4`. */
    val device: String,
    val label: String?,
    val fsType: String,
    val sizeBytes: Long,
    /** Where it is mounted, or null when it is not mounted. */
    val mountPoint: String?,
    /** Removable media (USB stick, SD card): lsblk's RM column. */
    val removable: Boolean,
    /** File system UUID (lsblk), the stable key for remembering things about the volume. */
    val uuid: String? = null,
) {
    /** Stable key: the UUID, else the device node. */
    val key: String get() = uuid ?: device

    /** The name the sidebar shows: the file system label, else the size, as Dolphin does. */
    val displayName: String get() = label?.takeIf { it.isNotBlank() } ?: "${formatSize(sizeBytes)} Volume"
}

/** A mounted drive: where, and whether it could only be mounted read-only. */
data class Mounted(val mountPoint: String, val readOnly: Boolean)

/**
 * Lists drives with `lsblk` and mounts them with `udisksctl`, as Dolphin does through UDisks2. Mounting an
 * internal drive may make the desktop's Polkit agent ask for a password; Wayfinder never sees it.
 */
object BlockDevices {

    // ── Control Panel ─────────────────────────────────────────────────────────

    private val LSBLK = listOf("lsblk", "-J", "-l", "-b", "-o", "PATH,LABEL,FSTYPE,SIZE,MOUNTPOINTS,TYPE,PARTTYPE,RM,UUID")

    // Device types that hold a file system a user opens. Loop devices (snaps, images) are left out.
    private val DEVICE_TYPES = setOf("part", "disk", "rom")

    // Not browsable: swap, containers of other volumes, and encrypted volumes (not supported yet).
    private val NOT_BROWSABLE = setOf("swap", "LVM2_member", "crypto_LUKS", "BitLocker", "linux_raid_member", "zfs_member", "bcache")

    // Partition types UDisks hides as well: EFI system, Microsoft reserved, Windows recovery and BIOS boot (GPT);
    // EFI and hidden recovery (MBR).
    private val HIDDEN_PARTITION_TYPES = setOf(
        "c12a7328-f81f-11d2-ba4b-00a0c93ec93b",
        "e3c9e316-0b5c-4db8-817d-f92df00215ae",
        "de94bba4-06d1-4d40-a16a-bfd50179d6ac",
        "21686148-6449-6e6f-744e-656564454649",
        "0xef",
        "0x27",
    )

    // The system's own mounts. Home and File System are already in the sidebar.
    private val SYSTEM_MOUNTS = setOf("/", "[SWAP]", "/boot", "/efi", "/home", "/usr", "/var", "/opt", "/srv", "/tmp", "/root", "/nix", "/recovery")
    private val SYSTEM_MOUNT_PREFIXES = listOf("/boot/", "/usr/", "/var/", "/nix/", "/snap/")

    // ── Listing ───────────────────────────────────────────────────────────────

    /** Drives to show, in lsblk's order; empty when lsblk is missing or fails. Blocking: call it off the UI thread. */
    fun list(): List<BlockDevice> = runCatching {
        val process = ProcessBuilder(LSBLK).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        val output = process.inputStream.bufferedReader().readText()
        process.waitFor()
        parse(output)
    }.getOrDefault(emptyList())

    /** Parses `lsblk -J -l` output and keeps the devices a file manager shows. */
    internal fun parse(json: String): List<BlockDevice> {
        val devices = JSONObject(json).optJSONArray("blockdevices") ?: return emptyList()
        return (0 until devices.length()).mapNotNull { i -> toDrive(devices.getJSONObject(i)) }
    }

    private fun toDrive(o: JSONObject): BlockDevice? {
        val path = o.text("path") ?: return null
        val type = o.text("type") ?: return null
        val fsType = o.text("fstype") ?: return null
        if (type !in DEVICE_TYPES || fsType in NOT_BROWSABLE) return null
        if (o.text("parttype")?.lowercase()?.let { it in HIDDEN_PARTITION_TYPES } == true) return null
        val size = o.optLong("size")
        if (size <= 0) return null
        // Older lsblk writes [null] for an unmounted device; optString turns null into "".
        val mounts = o.optJSONArray("mountpoints")
            ?.let { array -> (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotEmpty) } }
            .orEmpty()
        // One system mount hides the device: a btrfs root also mounted at /home is still the system disk.
        if (mounts.any(::isSystemMount)) return null
        val rm = o.opt("rm")
        return BlockDevice(path, o.text("label"), fsType, size, mounts.firstOrNull(), removable = rm == true || rm == "1", uuid = o.text("uuid"))
    }

    private fun isSystemMount(mountPoint: String) =
        mountPoint in SYSTEM_MOUNTS || SYSTEM_MOUNT_PREFIXES.any { mountPoint.startsWith(it) }

    // optString gives "" for a missing key and for JSON null.
    private fun JSONObject.text(key: String): String? = optString(key).takeIf { it.isNotEmpty() }

    // ── Mounting ──────────────────────────────────────────────────────────────

    /**
     * Mounts [device] with UDisks and returns where it went. Blocks until done, also while the Polkit agent waits
     * for the password, so call it off the UI thread. A failure's message is udisksctl's own reason.
     */
    fun mount(device: String, readOnly: Boolean = false): Result<String> =
        runUdisks("mount", device, readOnly).mapCatching { output ->
            mountPointIn(output)
                ?: list().firstOrNull { it.device == device }?.mountPoint
                ?: error("udisksctl did not say where it mounted $device")
        }

    /** Mounts read-write; when the file system refuses (NTFS left dirty by Windows Fast Startup) retries read-only. */
    fun mountWithFallback(device: String, readOnlyFirst: Boolean = false, onRetry: () -> Unit = {}): Result<Mounted> {
        // A volume known to need it skips the read-write attempt: one password prompt instead of two.
        if (readOnlyFirst) mount(device, readOnly = true).getOrNull()?.let { return Result.success(Mounted(it, readOnly = true)) }
        val first = mount(device)
        first.getOrNull()?.let { return Result.success(Mounted(it, readOnly = false)) }
        val failure = first.exceptionOrNull() ?: return Result.failure(IllegalStateException("unknown error"))
        val reason = failure.message.orEmpty()
        alreadyMountedAt(reason)?.let { return Result.success(Mounted(it, readOnly = false)) }
        if (!shouldRetryReadOnly(reason)) return Result.failure(failure)
        // Report the read-write reason when both fail: it says what is wrong.
        onRetry()
        return mount(device, readOnly = true).fold({ Result.success(Mounted(it, readOnly = true)) }, { Result.failure(failure) })
    }

    /** Unmounts [device] with UDisks. Blocking. */
    fun unmount(device: String): Result<Unit> = runUdisks("unmount", device).map { }

    internal fun udisksCommand(verb: String, device: String, readOnly: Boolean = false): List<String> =
        listOf("udisksctl", verb, "-b", device) + if (readOnly) listOf("-o", "ro") else emptyList()

    private fun runUdisks(verb: String, device: String, readOnly: Boolean = false): Result<String> = runCatching {
        val process = try {
            ProcessBuilder(udisksCommand(verb, device, readOnly)).redirectErrorStream(true).start()
        } catch (e: java.io.IOException) {
            error("udisksctl is not installed (package udisks2)")
        }
        val started = System.nanoTime()
        val output = process.inputStream.bufferedReader().readText().trim()
        val code = process.waitFor()
        System.getLogger("BlockDevices").log(System.Logger.Level.DEBUG, "udisksctl $verb $device ro=$readOnly exit=$code ${(System.nanoTime() - started) / 1_000_000} ms")
        if (code != 0) error(reasonIn(output))
        output
    }

    // Failures a read-only retry cannot fix: the password, a busy or already mounted device, no udisksctl.
    private val NO_RETRY = listOf("not authorized", "authentication", "dismissed", "cancel", "already mounted", "busy", "not installed")

    /** True when a read-only mount may succeed where the read-write one failed. */
    internal fun shouldRetryReadOnly(reason: String): Boolean = NO_RETRY.none { it in reason.lowercase() }

    /** ``Device /dev/sda1 is already mounted at `/run/media/me/X'.`` */
    internal fun alreadyMountedAt(output: String): String? =
        Regex("already mounted at [`'\"]([^'\"]+)['\"]").find(output)?.groupValues?.get(1)

    /** `Mounted /dev/sda1 at /run/media/me/Transcend` (older udisks end the line with a full stop). */
    internal fun mountPointIn(output: String): String? = output.lineSequence()
        .firstOrNull { it.startsWith("Mounted ") && " at " in it }
        ?.substringAfter(" at ")?.trim()?.removeSuffix(".")

    /** The end of udisksctl's error, such as `Not authorized to perform operation`. */
    internal fun reasonIn(output: String): String =
        output.lineSequence().lastOrNull { it.isNotBlank() }?.substringAfterLast(": ")?.trim()?.take(160)
            ?.takeIf { it.isNotEmpty() } ?: "unknown error"
}
