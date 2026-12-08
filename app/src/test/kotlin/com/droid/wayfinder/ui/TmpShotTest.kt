package com.droid.wayfinder.ui

import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.test.*
import com.droid.wayfinder.platform.DesktopOpen
import com.droid.wayfinder.ui.theme.WayfinderTheme
import java.io.File
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class TmpShotTest {
    @Test fun shot() = runComposeUiTest {
        val f = File.createTempFile("photo", ".png").apply { writeBytes(File("../packaging/wayfinder.png").readBytes()) }
        val found = DesktopOpen.appsFor(f.path)
        setContent { WayfinderTheme { OpenWithDialog(Dialog.OpenWith(f.path, found.apps, found.type, found.description, found.all), {}) { _, _ -> } } }
        fun save(name: String) {
            waitForIdle(); Thread.sleep(1500); waitForIdle()
            val image = onNode(isDialog()).captureToImage()
            File("/tmp/claude-1000/s/403004264136/scratchpad/$name.png").writeBytes(Image.makeFromBitmap(image.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        }
        save("openwith")
        onNodeWithText("Other applications…").performClick()
        save("openwith-all")
        f.delete()
    }
}
