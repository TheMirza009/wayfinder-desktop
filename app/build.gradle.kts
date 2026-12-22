import java.nio.file.FileSystems
import java.nio.file.Files
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
  alias(libs.plugins.kotlin.jvm)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.compose.multiplatform)
}

kotlin { jvmToolchain(25) }

// Generates com.droid.wayfinder.R (string ids) and STRING_TABLE from res/values/strings.xml.
val generateStrings = tasks.register<GenerateStringsTask>("generateStrings") {
  source.set(layout.projectDirectory.file("src/main/res/values/strings.xml"))
  outputDir.set(layout.buildDirectory.dir("generated/strings/kotlin"))
}
kotlin.sourceSets["main"].kotlin.srcDir(generateStrings.map { it.outputDir })

dependencies {
  implementation(libs.compose.desktop.linux)
  implementation(libs.compose.material3)
  implementation(libs.compose.material.icons.extended)
  implementation(libs.lifecycle.viewmodel)
  implementation(libs.lifecycle.runtime.compose)
  implementation(libs.kotlinx.coroutines.swing)
  implementation(libs.coil.compose)
  implementation(libs.icu4j)
  implementation(libs.org.json)
  implementation(libs.androidx.annotation)
  // EXIF / image header metadata for Properties (replaces androidx.exifinterface).
  implementation("com.drewnoakes:metadata-extractor:2.22.0")
  // PDF pages for Quick Look.
  implementation("org.apache.pdfbox:pdfbox:3.0.8")

  implementation("com.hierynomus:smbj:0.14.0")
  implementation("com.rapid7.client:dcerpc:0.12.0")
  // dcerpc drags in guava 18 (CVE-2018-10237, CVE-2020-8908, CVE-2023-2976); it only uses stable io/base APIs.
  implementation("com.google.guava:guava:33.7.2-jre")
  // 1.80 is affected by CVE-2025-14813 (fixed in 1.80.2 / 1.81.1+).
  implementation("org.bouncycastle:bcprov-jdk18on:1.86")
  implementation("org.slf4j:slf4j-nop:1.7.36")
  // WebDAV (PROPFIND/GET/PUT/MKCOL/MOVE/DELETE) and FTP/FTPS network locations.
  implementation("com.squareup.okhttp3:okhttp:4.12.0")
  implementation("commons-net:commons-net:3.13.0")
  implementation("org.apache.commons:commons-compress:1.27.1")
  // XmlPullParser implementation for the WebDAV multistatus parser (Android had one built in).
  implementation("net.sf.kxml:kxml2:2.3.0")
  // Native Wayland window (docs/kdt-wayland-plan.md). Its native library is Wayfinder's patched build
  // (packaging/kdt-native.sh), never KDT's own: 0.0.90's crashes when a drag out ends on Hyprland.
  implementation("org.jetbrains.kotlin-desktop-toolkit:kotlin-desktop-toolkit-common:0.0.90") {
    exclude(group = "org.jetbrains.kotlin-desktop-toolkit", module = "kotlin-desktop-toolkit-linux-x64")
  }

  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.compose.ui.test.junit4)
  testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
  testImplementation("org.apache.ftpserver:ftpserver-core:1.2.0")
}

// The patched KDT native library: packaging/kdt-native.sh writes build/kdt-native/kdt/libdesktop_linux_x64.so,
// which the jar then carries as /kdt/libdesktop_linux_x64.so. Missing (script not run): no native Wayland window.
sourceSets.main.configure { resources.srcDir(layout.buildDirectory.dir("kdt-native")) }

configurations.all {
  // dcerpc drags in an old BouncyCastle that clashes with bcprov-jdk18on.
  exclude(group = "org.bouncycastle", module = "bcprov-jdk15on")
  // guava 18 (via dcerpc) already contains ListenableFuture.
  exclude(group = "com.google.guava", module = "listenablefuture")
}

tasks.test {
  maxHeapSize = "1536m"
  // No display in tests: view model tests must not touch the real system clipboard.
  systemProperty("java.awt.headless", "true")
  // Tests must never read or write the user's real ~/.config/wayfinder or ~/.cache/wayfinder (see AppDirs).
  val testDirs = layout.buildDirectory.dir("test-xdg").get().asFile
  systemProperty("wayfinder.configDir", testDirs.resolve("config").path)
  systemProperty("wayfinder.cacheDir", testDirs.resolve("cache").path)
  systemProperty("wayfinder.dataDir", testDirs.resolve("data").path)
}

compose.desktop.application {
  mainClass = "com.droid.wayfinder.MainKt"
  // Package and run with JDK 25, whatever Gradle itself runs on: ProGuard cannot read newer class files.
  javaHome = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    .get().metadata.installationPath.asFile.absolutePath
  // Releases (createReleaseDistributable) are shrunk and optimised by ProGuard.
  buildTypes.release.proguard.configurationFiles.from(project.file("proguard-rules.pro"))
  jvmArgs += listOf(
    "-Dfile.encoding=UTF-8",
    // Skiko loads its native library; without this Java warns on every launch.
    "--enable-native-access=ALL-UNNAMED",
    // Lets Main.kt name the X11 window class.
    "--add-opens=java.desktop/sun.awt.X11=ALL-UNNAMED",
    // Memory (docs/smooth-motion-plan-2.md, Phase 4): give heap back after a collection that leaves most of it
    // free, and use 8-byte object headers. Nothing here runs on a timer: platform/MemoryReturn.kt starts those
    // collections when nobody is using Wayfinder.
    "-XX:MinHeapFreeRatio=10",
    "-XX:MaxHeapFreeRatio=30",
    "-XX:+UseCompactObjectHeaders",
    // Map the startup cache (packaging/install.sh) where it was made for, instead of at a random address: moving it
    // makes a private copy of about 27 MB. Java falls back to moving it when that address is taken.
    "-XX:+UnlockDiagnosticVMOptions",
    "-XX:ArchiveRelocationMode=0",
  )
  nativeDistributions {
    targetFormats(TargetFormat.AppImage)
    packageName = "wayfinder"
    packageVersion = "3.4.0"
    // `./gradlew :app:suggestRuntimeModules` plus what is only loaded through reflection or service lookup.
    // A missing module fails at run time, so check every protocol and preview after changing this.
    modules(
      "java.instrument", "java.management", "java.naming", "java.rmi", "java.security.jgss", "java.sql", "jdk.unsupported",
      "jdk.crypto.cryptoki", "jdk.crypto.ec", // TLS: OneDrive, Dropbox, WebDAV, FTPS
      "jdk.naming.dns", "jdk.security.auth", // SMB
      "jdk.charsets", "jdk.localedata", "jdk.zipfs",
      "jdk.jfr", // packaging/bench.sh --jfr
    )
  }
}

// ProGuard rewrites classes, so a signed jar (BouncyCastle, used by SMB) no longer matches its signature and
// Java refuses to load it. Dropping the signature files makes it an ordinary jar.
tasks.matching { it.name == "proguardReleaseJars" }.configureEach {
  doLast {
    outputs.files.asFileTree.filter { it.extension == "jar" }.forEach { jar ->
      FileSystems.newFileSystem(jar.toPath()).use { zip ->
        val metaInf = zip.getPath("META-INF")
        if (Files.isDirectory(metaInf)) {
          Files.newDirectoryStream(metaInf, "*.{SF,RSA,DSA,EC}").use { signatures ->
            signatures.toList().forEach(Files::delete)
          }
        }
      }
    }
  }
}

// ── Port gate ─────────────────────────────────────────────────────────────
// Files not yet ported to desktop, relative to src/main/kotlin and src/test/kotlin.
// Remove a line when its file compiles. Both lists must be empty at the end of Phase 12.
val notYetPorted = emptyList<String>()
val testsNotYetPorted = listOf(
  "com/droid/wayfinder/data/CloudAndSmbCoverageTest.kt",
  "com/droid/wayfinder/data/recent/RecentFilesAndFilterTest.kt",
  "com/droid/wayfinder/qa/AboutDialogAndIconTest.kt",
  "com/droid/wayfinder/qa/AdaptiveCertificationTest.kt",
  "com/droid/wayfinder/qa/AddressBarAutocompleteUiTest.kt",
  "com/droid/wayfinder/qa/AppRootUiTest.kt",
  "com/droid/wayfinder/qa/BrowserViewModelQaTest.kt",
  "com/droid/wayfinder/qa/CaptionAndTouchTargetsTest.kt",
  "com/droid/wayfinder/qa/CompactPortraitLayoutTest.kt",
  "com/droid/wayfinder/qa/DarkThemeContrastTest.kt",
  "com/droid/wayfinder/qa/DesktopTooltipsScrollbarsAndDragTest.kt",
  "com/droid/wayfinder/qa/DetailsColumnsCustomizationTest.kt",
  "com/droid/wayfinder/qa/DialogsUiTest.kt",
  "com/droid/wayfinder/qa/DropboxUiTest.kt",
  "com/droid/wayfinder/qa/LocalizationAndScalingTest.kt",
  "com/droid/wayfinder/qa/LocalizationSupportTest.kt",
  "com/droid/wayfinder/qa/MediaStoreAndDocumentUriOpenTest.kt",
  "com/droid/wayfinder/qa/NetworkThumbnailsAndIntentRoutingTest.kt",
  "com/droid/wayfinder/qa/KeyboardFocusNavigationTest.kt",
  "com/droid/wayfinder/qa/KeyboardShortcutsUiTest.kt",
  "com/droid/wayfinder/qa/MarqueeSelectionUiTest.kt",
  "com/droid/wayfinder/qa/OneDriveUiTest.kt",
  "com/droid/wayfinder/qa/OpenFileWriteGrantTest.kt",
  "com/droid/wayfinder/qa/OpenLocalMediaStoreUriTest.kt",
  "com/droid/wayfinder/qa/OpenPathApkAndThumbnailTest.kt",
  "com/droid/wayfinder/qa/PermissionAndPickerUiTest.kt",
  "com/droid/wayfinder/qa/PhonePortraitUiTest.kt",
  "com/droid/wayfinder/qa/PickerUriAndExternalVolumeTest.kt",
  "com/droid/wayfinder/qa/QaHarness.kt",
  "com/droid/wayfinder/qa/QuickLookMediaPreviewTest.kt",
  "com/droid/wayfinder/qa/RecentsFilterUiTest.kt",
  "com/droid/wayfinder/qa/ResponsiveUiAndQuickLookTest.kt",
  "com/droid/wayfinder/qa/SettingsAndIntegrationsTest.kt",
  "com/droid/wayfinder/qa/SelectionToolbarUiTest.kt",
  "com/droid/wayfinder/qa/ShortcutAndSemanticsParityTest.kt",
  "com/droid/wayfinder/qa/SmokeUiTest.kt",
  "com/droid/wayfinder/qa/StatusBarVisibilityTest.kt",
  "com/droid/wayfinder/qa/StrictMainThreadAndRemoteBudgetTest.kt",
  "com/droid/wayfinder/qa/TitleBarTabInteractionTest.kt",
  "com/droid/wayfinder/qa/TrashSubfolderGuardsTest.kt",
  "com/droid/wayfinder/qa/UserBuildCompatibilityTest.kt",
  "com/droid/wayfinder/qa/ViewportAndDialogLayoutGuardTest.kt",
  "com/droid/wayfinder/qa/WebDavIntegrationTest.kt",
  "com/droid/wayfinder/qa/ZipAdvancedUiTest.kt",
  "com/droid/wayfinder/security/AddressAutocompleteSecurityTest.kt",
  "com/droid/wayfinder/security/OpenPrsFuzzTest.kt",
  "com/droid/wayfinder/security/ParserFuzzTest.kt",
  "com/droid/wayfinder/ServerStoreAndActivityCoverageTest.kt",
  "com/droid/wayfinder/ui/preview/QuickLookAndMenusCoverageTest.kt",
)
sourceSets {
  main { kotlin.exclude(notYetPorted) }
  test { kotlin.exclude(testsNotYetPorted) }
}

// The window icon is the same picture the desktop entry uses.
tasks.processResources { from(rootProject.file("packaging/wayfinder.png")) }

// ── String resources ──────────────────────────────────────────────────────
abstract class GenerateStringsTask : DefaultTask() {
  @get:InputFile @get:PathSensitive(PathSensitivity.RELATIVE) abstract val source: RegularFileProperty
  @get:OutputDirectory abstract val outputDir: DirectoryProperty

  @TaskAction fun generate() {
    val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(source.get().asFile)
    val nodes = doc.getElementsByTagName("string")
    val names = ArrayList<String>()
    val values = ArrayList<String>()
    for (i in 0 until nodes.length) {
      val element = nodes.item(i) as org.w3c.dom.Element
      names += element.getAttribute("name")
      values += unescape(element.textContent)
    }
    val dir = outputDir.get().asFile.resolve("com/droid/wayfinder").apply { deleteRecursively(); mkdirs() }
    dir.resolve("R.kt").writeText(buildString {
      append("// Generated from res/values/strings.xml. Do not edit.\npackage com.droid.wayfinder\n\nobject R {\n    object string {\n")
      names.forEachIndexed { i, name -> append("        const val $name = $i\n") }
      append("    }\n}\n")
    })
    dir.resolve("StringTable.kt").writeText(buildString {
      append("// Generated from res/values/strings.xml. Do not edit.\npackage com.droid.wayfinder\n\ninternal val STRING_TABLE: Array<String> = arrayOf(\n")
      values.forEach { append("    \"").append(kotlinLiteral(it)).append("\",\n") }
      append(")\n")
    })
  }

  // Android resource text rules: surrounding quotes keep whitespace verbatim, otherwise runs collapse to one space.
  private fun unescape(raw: String): String {
    val quoted = raw.length >= 2 && raw.startsWith("\"") && raw.endsWith("\"")
    val text = if (quoted) raw.substring(1, raw.length - 1) else raw.trim().replace(Regex("\\s+"), " ")
    val out = StringBuilder()
    var i = 0
    while (i < text.length) {
      val c = text[i]
      if (c != '\\' || i == text.lastIndex) { out.append(c); i++; continue }
      when (val next = text[i + 1]) {
        'n' -> out.append('\n')
        't' -> out.append('\t')
        'u' -> { out.append(text.substring(i + 2, i + 6).toInt(16).toChar()); i += 4 }
        else -> out.append(next)
      }
      i += 2
    }
    return out.toString()
  }

  private fun kotlinLiteral(s: String) = buildString {
    for (c in s) when (c) {
      '\\' -> append("\\\\")
      '"' -> append("\\\"")
      '$' -> append("\\$")
      '\n' -> append("\\n")
      '\t' -> append("\\t")
      else -> append(c)
    }
  }
}
