// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.platform

import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.Executors

/**
 * Small key-value store with the subset of the SharedPreferences API Wayfinder uses.
 * One instance per file per process; reads are in memory, writes are flushed atomically on a background thread.
 */
class Prefs private constructor(private val file: File) {
    private val values: MutableMap<String, Any> = load()
    private var writePending = false // guarded by values

    val all: Map<String, Any> get() = synchronized(values) { HashMap(values) }
    fun contains(key: String) = synchronized(values) { key in values }
    fun getString(key: String, default: String?): String? = get(key) ?: default
    fun getBoolean(key: String, default: Boolean): Boolean = get(key) ?: default
    fun getInt(key: String, default: Int): Int = get<Number>(key)?.toInt() ?: default
    fun getFloat(key: String, default: Float): Float = get<Number>(key)?.toFloat() ?: default
    fun edit() = Editor()

    inner class Editor {
        private val changes = LinkedHashMap<String, Any?>()
        fun putString(key: String, value: String?) = apply { changes[key] = value }
        fun putBoolean(key: String, value: Boolean) = apply { changes[key] = value }
        fun putInt(key: String, value: Int) = apply { changes[key] = value }
        fun putFloat(key: String, value: Float) = apply { changes[key] = value }
        fun remove(key: String) = apply { changes[key] = null }
        fun apply() {
            synchronized(values) {
                changes.forEach { (key, value) -> if (value == null) values.remove(key) else values[key] = value }
                if (writePending) return
                writePending = true
            }
            // Changes made before the writer gets here go out in the same write.
            writer.execute {
                write(synchronized(values) { writePending = false; JSONObject(values).toString() })
            }
        }
    }

    private inline fun <reified T> get(key: String): T? = synchronized(values) { values[key] as? T }

    private fun load(): MutableMap<String, Any> {
        if (!file.isFile) return HashMap()
        val json = JSONObject(file.readText())
        return json.keySet().associateWithTo(HashMap()) { json.get(it) }
    }

    // Write to a temp file, then rename over the target, so a crash never leaves a half-written file.
    private fun write(text: String) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text)
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    companion object {
        // Daemon thread: it must not keep the JVM alive after the last window closes.
        // Daemon threads keep running while shutdown hooks run, so the flush() in Main.kt's hook still completes.
        private val writer = Executors.newSingleThreadExecutor { Thread(it, "prefs-writer").apply { isDaemon = true } }
        private val open = HashMap<String, Prefs>()

        /** The shared store `<dir>/<name>.json` (one instance per file). */
        fun open(name: String, dir: File = AppDirs.config): Prefs = synchronized(open) {
            val file = File(dir, "$name.json")
            open.getOrPut(file.absolutePath) { Prefs(file) }
        }

        /** Blocks until pending writes are on disk. Called from the shutdown hook in Main.kt and from tests. */
        fun flush() { writer.submit {}.get() }
    }
}
