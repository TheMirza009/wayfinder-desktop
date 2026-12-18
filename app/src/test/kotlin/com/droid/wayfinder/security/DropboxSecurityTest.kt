// Copyright 2026 The Wayfinder Authors
// SPDX-License-Identifier: Apache-2.0

package com.droid.wayfinder.security

import com.droid.wayfinder.data.cloud.DropboxAccount
import com.droid.wayfinder.data.cloud.DropboxAccountStore
import com.droid.wayfinder.data.cloud.DropboxAuthManager
import com.droid.wayfinder.data.cloud.DropboxOAuthCallbackBus
import com.droid.wayfinder.data.cloud.DropboxRestFileSystem
import com.droid.wayfinder.data.cloud.DropboxTokens
import com.droid.wayfinder.data.fs.FsPath
import com.droid.wayfinder.data.cloud.TokenCipher
import com.droid.wayfinder.platform.Prefs
import com.sun.net.httpserver.HttpServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.net.URI
import java.util.UUID

class DropboxSecurityTest {

    @get:Rule val tmp = TemporaryFolder()
    private val prefs by lazy { Prefs.open("t-${UUID.randomUUID()}", tmp.newFolder()) }
    private var server: HttpServer? = null

    private object TestCipher : TokenCipher {
        override fun encrypt(plain: String): String = "ENC:$plain"
        override fun decrypt(encoded: String): String? = encoded.removePrefix("ENC:").takeIf { encoded.startsWith("ENC:") }
    }

    @After
    fun tearDown() {
        Prefs.flush()
        server?.stop(0)
        server = null
    }

    @Test
    fun hostileEntriesDeletedTagsTraversalSegmentsAndDownloadRedirectsAreBlocked() {
        val srv = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server = srv
        srv.createContext("/2/files/list_folder") { ex ->
            val json = """
                {
                  "entries": [
                    {".tag": "file", "name": "..", "size": 10},
                    {".tag": "file", "name": ".", "size": 10},
                    {".tag": "file", "name": "evil/../../etc/passwd", "size": 10},
                    {".tag": "file", "name": "bad\u0000name.txt", "size": 10},
                    {".tag": "deleted", "name": "removed.txt"},
                    {".tag": "file", "name": "Clean Spec (2026).pdf", "size": 8192}
                  ],
                  "has_more": false
                }
            """.trimIndent().toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, json.size.toLong())
            ex.responseBody.use { it.write(json) }
        }
        srv.createContext("/2/files/download") { ex ->
            ex.responseHeaders.add("Location", "http://evil.attacker.example/steal-token")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }
        srv.start()
        val base = "http://127.0.0.1:${srv.address.port}"

        val store = DropboxAccountStore(prefs = prefs, cipher = TestCipher)
        store.save(
            DropboxAccount(
                accountId = "sec@dropbox.example",
                email = "sec@dropbox.example",
                appKey = "wayfinderappkey1",
            ),
            DropboxTokens("AT_SEC", "RT_SEC", System.currentTimeMillis() + 3_600_000L),
        )
        val auth = DropboxAuthManager(store = store, apiBaseUrl = base, clientOverride = OkHttpClient())
        val fs = DropboxRestFileSystem(
            tempDir = tmp.newFolder(),
            store = store,
            auth = auth,
            apiBaseUrl = base,
            contentBaseUrl = base,
        )

        val listed = fs.list("dropbox://sec@dropbox.example")
        assertEquals(listOf("Clean Spec (2026).pdf"), listed.map { it.name })

        assertNull(fs.stat("dropbox://sec@dropbox.example/../etc/passwd"))
        try {
            fs.openInput("dropbox://sec@dropbox.example/a/../b")
            fail("Expected IOException on dot-dot segment")
        } catch (_: IOException) {}

        try {
            fs.openInput("dropbox://sec@dropbox.example/Clean Spec (2026).pdf")
            fail("Expected IOException on unexpected HTTP redirect")
        } catch (e: IOException) {
            assertTrue(e.message.orEmpty().contains("Refusing unexpected redirect", ignoreCase = true))
        }

        // Parent of Dropbox root is null (never escapes into virtual Network SMB_ROOT)
        assertNull(FsPath.parent("dropbox://sec@dropbox.example"))
        assertEquals("dropbox://sec@dropbox.example", FsPath.parent("dropbox://sec@dropbox.example/Projects"))
    }

    @Test
    fun unsolicitedOAuthCallbacksAreRejected() {
        assertFalse(
            DropboxOAuthCallbackBus.deliver(
                URI.create("com.droid.wayfinder.dropbox://oauth?code=INJECTED&state=SPOOFED"),
            ),
        )
        assertFalse(
            DropboxOAuthCallbackBus.deliver(
                URI.create("https://evil.example/oauth?code=INJECTED&state=SPOOFED"),
            ),
        )
    }

    @Test
    fun dropboxSourcesCarryApacheHeaderAndNeverEmbedClientSecret() {
        val root = sequenceOf(File("."), File(".."))
            .map { it.canonicalFile }
            .first { File(it, "app/build.gradle.kts").isFile }
        val dropboxSources = listOf(
            File(root, "app/src/main/kotlin/com/droid/wayfinder/data/cloud/DropboxAccountStore.kt"),
            File(root, "app/src/main/kotlin/com/droid/wayfinder/data/cloud/DropboxAuthManager.kt"),
            File(root, "app/src/main/kotlin/com/droid/wayfinder/data/cloud/DropboxRestFileSystem.kt"),
            File(root, "app/src/main/kotlin/com/droid/wayfinder/ui/dialogs/DropboxDialog.kt"),
        )
        for (src in dropboxSources) {
            val text = src.readText()
            assertTrue("${src.name} must carry Apache-2.0 SPDX header", text.contains("SPDX-License-Identifier: Apache-2.0"))
            assertFalse("${src.name} must never embed an OAuth client_secret", text.contains("client_secret", ignoreCase = true))
        }
        assertTrue(File(root, "PRIVACY.md").readText().contains("Dropbox"))
        assertTrue(File(root, "docs/privacy.html").readText().contains("Dropbox"))
    }
}
