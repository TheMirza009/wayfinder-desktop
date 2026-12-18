// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.fs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReadOnlyDrivesTest {
    @Test
    fun roundTripsAddsAndRemoves() {
        var keys = ReadOnlyDrives.parse(null)
        assertTrue(keys.isEmpty())
        keys = ReadOnlyDrives.add(keys, "uuid-1")
        keys = ReadOnlyDrives.add(keys, "/dev/sdb1")
        keys = ReadOnlyDrives.add(keys, " ")
        assertEquals(setOf("uuid-1", "/dev/sdb1"), ReadOnlyDrives.parse(ReadOnlyDrives.serialize(keys)))
        assertEquals(setOf("/dev/sdb1"), ReadOnlyDrives.remove(keys, "uuid-1"))
    }

    @Test
    fun parsesUuidAndKeyFallsBackToTheDevice() {
        val json = """{"blockdevices":[{"path":"/dev/sdb1","label":"X","fstype":"ntfs","size":1000,"mountpoints":[null],"type":"part","parttype":null,"rm":false,"uuid":"AB12"},
            {"path":"/dev/sdb2","label":null,"fstype":"ext4","size":1000,"mountpoints":[null],"type":"part","parttype":null,"rm":false,"uuid":null}]}"""
        val drives = BlockDevices.parse(json)
        assertEquals("AB12", drives[0].key)
        assertEquals("/dev/sdb2", drives[1].key)
    }
}
