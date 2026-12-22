# For createReleaseDistributable. Compose adds its own rules for Compose, Skiko and coroutines.
# ProGuard removes what it cannot see being used, so anything loaded by name or by service lookup is
# kept here. A missing rule fails at run time, not at build time: test the release build after changes.

# The app's own code is small; keeping it whole costs little.
-keep class com.droid.wayfinder.** { *; }

# Network protocols and archives: small, and most of their paths only run against a real server or file.
-keep class okhttp3.** { *; }
-keep class okio.** { *; }
# (Without pack200, which needs a library that is not shipped.)
-keep class !org.apache.commons.compress.harmony.**,!org.apache.commons.compress.compressors.pack200.**,org.apache.commons.compress.** { *; }
-keep class org.apache.commons.net.** { *; }

# SMB, and the security providers and event bus it loads by reflection.
-keep class com.hierynomus.** { *; }
-keep class com.rapid7.** { *; }
-keep class net.engio.mbassy.** { *; }
-keep class org.bouncycastle.** { *; }

# PDF previews, image metadata, WebDAV XML, plurals and image loading.
-keep class org.apache.pdfbox.** { *; }
-keep class org.apache.fontbox.** { *; }
-keep class org.apache.commons.logging.** { *; }
-keep class com.drew.** { *; }
-keep class org.kxml2.** { *; }
-keep class org.xmlpull.** { *; }
-keep class com.ibm.icu.** { *; }
-keep class coil3.** { *; }

# References to optional libraries that are not shipped.
-dontwarn org.apache.commons.**
-dontwarn org.apache.pdfbox.**
-dontwarn okhttp3.internal.platform.**
-dontwarn net.engio.mbassy.**
-dontwarn com.google.common.**
-dontwarn com.rapid7.client.**
# kotlin-desktop-toolkit (platform/kdt): its Kotlin side and its native library call each other by name.
-keep class org.jetbrains.desktop.** { *; }
-dontwarn org.jetbrains.desktop.**
# platform/kdt replaces this Compose class with app/src/main/kotlin/androidx/compose/ui/Actuals.desktop.kt;
# KdtMode checks its WAYFINDER_SHADOW field to know which one loaded.
-keep class androidx.compose.ui.Actuals_desktopKt { *; }
# Used by name from platform/kdt/KdtWindow.kt.
-keep class androidx.compose.ui.input.key.KeyEvent_desktopKt { *; }
-keep class androidx.compose.ui.input.pointer.AwtCursor { *; }
