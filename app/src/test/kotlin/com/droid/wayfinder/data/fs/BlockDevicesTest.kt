// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.fs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.droid.wayfinder.data.browse.formatSize

class BlockDevicesTest {
    private val thisMachine = """
        {"blockdevices": [
          {"path":"/dev/sda","label":null,"fstype":null,"size":1024209543168,"mountpoints":[],"type":"disk","parttype":null,"rm":false},
          {"path":"/dev/sda1","label":"Transcend","fstype":"exfat","size":751618228224,"mountpoints":[],"type":"part","parttype":"0x7","rm":false},
          {"path":"/dev/sda2","label":null,"fstype":"vfat","size":2147483648,"mountpoints":["/boot/efi"],"type":"part","parttype":"0xc","rm":false},
          {"path":"/dev/sda3","label":"endeavouros","fstype":"ext4","size":270442782720,"mountpoints":["/"],"type":"part","parttype":"0x83","rm":false},
          {"path":"/dev/sdb","label":null,"fstype":null,"size":0,"mountpoints":[],"type":"disk","parttype":null,"rm":true},
          {"path":"/dev/zram0","label":"zram0","fstype":"swap","size":16560160768,"mountpoints":["[SWAP]"],"type":"disk","parttype":null,"rm":false},
          {"path":"/dev/nvme0n1","label":null,"fstype":null,"size":512110190592,"mountpoints":[],"type":"disk","parttype":null,"rm":false},
          {"path":"/dev/nvme0n1p1","label":null,"fstype":"vfat","size":104857600,"mountpoints":[],"type":"part","parttype":"c12a7328-f81f-11d2-ba4b-00a0c93ec93b","rm":false},
          {"path":"/dev/nvme0n1p2","label":null,"fstype":null,"size":16777216,"mountpoints":[],"type":"part","parttype":"e3c9e316-0b5c-4db8-817d-f92df00215ae","rm":false},
          {"path":"/dev/nvme0n1p3","label":null,"fstype":"ntfs","size":188576156160,"mountpoints":[],"type":"part","parttype":"ebd0a0a2-b9e5-4433-87c0-68b6b72699c7","rm":false},
          {"path":"/dev/nvme0n1p4","label":"Mercury","fstype":"ntfs","size":322436071424,"mountpoints":[],"type":"part","parttype":"ebd0a0a2-b9e5-4433-87c0-68b6b72699c7","rm":false},
          {"path":"/dev/nvme0n1p5","label":null,"fstype":"ntfs","size":970981376,"mountpoints":[],"type":"part","parttype":"de94bba4-06d1-4d40-a16a-bfd50179d6ac","rm":false}
        ]}
    """.trimIndent()

    @Test
    fun showsOnlyTheDataPartitionsOfThisMachine() {
        val drives = BlockDevices.parse(thisMachine)
        assertEquals(listOf("/dev/sda1", "/dev/nvme0n1p3", "/dev/nvme0n1p4"), drives.map { it.device })
        assertTrue(drives.all { it.mountPoint == null && !it.removable })
        assertEquals("Mercury", drives.last().displayName)
    }

    @Test
    fun unlabelledDriveIsNamedBySize() {
        val drive = BlockDevices.parse(thisMachine).first { it.device == "/dev/nvme0n1p3" }
        assertEquals("${formatSize(188576156160)} Volume", drive.displayName)
    }

    @Test
    fun keepsDrivesMountedOutsideTheSystem() {
        val json = """{"blockdevices":[{"path":"/dev/sdc1","label":"Data","fstype":"ext4","size":100,"mountpoints":["/mnt/data"],"type":"part","parttype":"0x83","rm":true}]}"""
        val drive = BlockDevices.parse(json).single()
        assertEquals("/mnt/data", drive.mountPoint)
        assertTrue(drive.removable)
    }

    @Test
    fun hidesBtrfsRootAlsoMountedAtHome() {
        val json = """{"blockdevices":[{"path":"/dev/sda2","label":null,"fstype":"btrfs","size":100,"mountpoints":["/home","/"],"type":"part","parttype":"0x83","rm":false}]}"""
        assertTrue(BlockDevices.parse(json).isEmpty())
    }

    @Test
    fun olderLsblkNullMountpointMeansNotMounted() {
        val json = """{"blockdevices":[{"path":"/dev/sdc1","label":"Stick","fstype":"vfat","size":100,"mountpoints":[null],"type":"part","parttype":"0xc","rm":"1"}]}"""
        val drive = BlockDevices.parse(json).single()
        assertNull(drive.mountPoint)
        assertTrue(drive.removable)
    }

    @Test
    fun readsMountPointFromUdisksctl() {
        assertEquals("/run/media/me/Mercury", BlockDevices.mountPointIn("Mounted /dev/nvme0n1p4 at /run/media/me/Mercury"))
        assertEquals("/run/media/me/Stick", BlockDevices.mountPointIn("Mounted /dev/sdc1 at /run/media/me/Stick."))
        assertNull(BlockDevices.mountPointIn("Error mounting"))
    }

    @Test
    fun reasonIsTheEndOfTheError() {
        val output = "Error mounting /dev/nvme0n1p4: GDBus.Error:org.freedesktop.UDisks2.Error.NotAuthorizedCanObtain: Not authorized to perform operation"
        assertEquals("Not authorized to perform operation", BlockDevices.reasonIn(output))
        assertEquals("unknown error", BlockDevices.reasonIn(""))
    }

    @Test
    fun readOnlyRetryOnlyWhenItCanHelp() {
        listOf("Not authorized to perform operation", "Authentication is required", "Dismissed", "Cancelled", "Device is already mounted", "Device or resource busy", "udisksctl is not installed")
            .forEach { assertEquals(it, false, BlockDevices.shouldRetryReadOnly(it)) }
        assertTrue(BlockDevices.shouldRetryReadOnly("volume is dirty and force flag is not set"))
        assertTrue(BlockDevices.shouldRetryReadOnly("wrong fs type"))
    }

    @Test
    fun alreadyMountedPointIsParsed() {
        assertEquals("/run/media/me/X", BlockDevices.alreadyMountedAt("Device /dev/sda1 is already mounted at `/run/media/me/X'."))
        assertNull(BlockDevices.alreadyMountedAt("Not authorized"))
    }

    @Test
    fun readOnlyAddsOption() {
        assertEquals(listOf("udisksctl", "mount", "-b", "/dev/sda1"), BlockDevices.udisksCommand("mount", "/dev/sda1"))
        assertEquals(listOf("udisksctl", "mount", "-b", "/dev/sda1", "-o", "ro"), BlockDevices.udisksCommand("mount", "/dev/sda1", readOnly = true))
    }
}
