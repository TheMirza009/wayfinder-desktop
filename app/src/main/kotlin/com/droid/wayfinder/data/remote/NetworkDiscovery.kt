// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.data.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext

data class DiscoveredHost(val label: String, val address: String)

/** Finds SMB servers on the LAN with a throttled on-demand port-445 scan. */
class NetworkDiscovery @JvmOverloads constructor(
    private val scope: CoroutineScope,
    private val maxConcurrentProbes: Int = DEFAULT_MAX_CONCURRENT_PROBES,
    private val probeDelayMs: Long = DEFAULT_PROBE_DELAY_MS,
    private val connectTimeoutMs: Int = DEFAULT_CONNECT_TIMEOUT_MS,
    private val minScanIntervalMs: Long = DEFAULT_MIN_SCAN_INTERVAL_MS,
    private val localIpv4Provider: (() -> String?)? = null,
    private val port445Probe: (suspend (String, Int) -> Boolean)? = null,
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    companion object {
        internal const val DEFAULT_MAX_CONCURRENT_PROBES = 8
        internal const val DEFAULT_PROBE_DELAY_MS = 15L
        internal const val DEFAULT_CONNECT_TIMEOUT_MS = 250
        internal const val DEFAULT_MIN_SCAN_INTERVAL_MS = 10_000L
    }

    private val _hosts = MutableStateFlow<List<DiscoveredHost>>(emptyList())
    val hosts: StateFlow<List<DiscoveredHost>> = _hosts
    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning
    private val _progress = MutableStateFlow(0f)
    /** Fraction of the subnet probed by the current scan, in steps of 5%. */
    val progress: StateFlow<Float> = _progress

    @Volatile private var started = false
    val isStarted: Boolean
        get() = started
    private var scanJob: Job? = null
    @Volatile private var hasCompletedScan = false
    @Volatile private var lastScanFinishedAtMs = 0L

    private fun add(found: DiscoveredHost) = _hosts.update { cur ->
        // Service names come from anyone on the LAN: bound their length and the list size.
        val h = found.copy(label = found.label.filter { it >= ' ' }.take(64).ifBlank { found.address })
        val existing = cur.indexOfFirst { it.address == h.address }
        when {
            existing < 0 && cur.size >= 256 -> cur
            existing < 0 -> (cur + h).sortedBy { it.label.lowercase() }
            // Prefer a real name over a bare IP label.
            cur[existing].label == cur[existing].address && h.label != h.address ->
                (cur.toMutableList().also { it[existing] = h }).sortedBy { it.label.lowercase() }
            else -> cur
        }
    }

    fun start() {
        synchronized(this) {
            if (started) return
            started = true
        }
        scan()
    }

    fun stop() {
        val oldScan: Job?
        synchronized(this) {
            started = false
            oldScan = scanJob
            scanJob = null
            _scanning.value = false
        }
        oldScan?.cancel()
    }

    /**
     * Sweeps the local `/24` IPv4 subnet on TCP port 445 with bounded concurrency ([maxConcurrentProbes] = 8)
     * and inter-probe pacing ([probeDelayMs]) so Wi-Fi/ARP tables and network firewalls are not flooded.
     * Passive refreshes respect [minScanIntervalMs]; explicit user Rescan passes [force] = `true`.
     */
    @JvmOverloads
    fun scan(force: Boolean = false) {
        synchronized(this) {
            if (scanJob?.isActive == true) return
            if (!force && hasCompletedScan && clockMs() - lastScanFinishedAtMs < minScanIntervalMs) return
            _scanning.value = true
            _progress.value = 0f
            lateinit var launched: Job
            launched = scope.launch(Dispatchers.IO) {
                var completedCleanly = false
                try {
                    val selfIp = localIpv4Provider?.invoke() ?: detectLocalIpv4() ?: return@launch
                    val prefix = selfIp.substringBeforeLast('.', missingDelimiterValue = "")
                    if (prefix.count { it == '.' } != 2) return@launch

                    val workerCount = maxConcurrentProbes.coerceIn(1, 32)
                    val nextHostOctet = AtomicInteger(1)
                    val probed = AtomicInteger(0)
                    (0 until workerCount).map {
                        async {
                            while (true) {
                                coroutineContext.ensureActive()
                                val host = nextHostOctet.getAndIncrement()
                                if (host > 254) break
                                val ip = "$prefix.$host"
                                if (ip == selfIp) continue
                                if (open445(ip)) {
                                    add(DiscoveredHost(ip, ip))
                                }
                                val step = probed.incrementAndGet() * 20 / 253
                                _progress.update { maxOf(it, (step / 20f).coerceAtMost(1f)) }
                                if (probeDelayMs > 0L) {
                                    delay(probeDelayMs)
                                }
                            }
                        }
                    }.awaitAll()
                    completedCleanly = true
                } finally {
                    if (completedCleanly) {
                        lastScanFinishedAtMs = clockMs()
                        hasCompletedScan = true
                    }
                    synchronized(this@NetworkDiscovery) {
                        if (scanJob === launched) {
                            scanJob = null
                            _scanning.value = false
                        }
                    }
                }
            }
            scanJob = launched
        }
    }

    // First site-local IPv4 address of an interface that is up and not loopback.
    private fun detectLocalIpv4(): String? = runCatching {
        java.net.NetworkInterface.networkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .flatMap { it.inetAddresses().toList() }
            .firstOrNull { it is java.net.Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()

    private suspend fun open445(ip: String): Boolean {
        val custom = port445Probe
        if (custom != null) return custom(ip, connectTimeoutMs)
        return withContext(Dispatchers.IO) {
            try {
                Socket().use {
                    it.connect(InetSocketAddress(ip, 445), connectTimeoutMs)
                    true
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        }
    }
}
