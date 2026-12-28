package com.nighthawkapps.lib.android.ui.sketch

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.SketchGround
import com.nighthawkapps.lib.android.ui.design.theme.AppThemeVariant
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The street has to reach all four corners of a tablet, an unfolded phone and a wide window. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SketchStreetTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    @Config(sdk = [34], qualifiers = "w411dp-h914dp-xhdpi")
    fun phone() = check("phone", SketchScene.STREET, AppThemeVariant.CYBERPUNK)

    @Test
    @Config(sdk = [34], qualifiers = "w790dp-h884dp-xhdpi")
    fun fold_dark() = check("fold", SketchScene.STREET, AppThemeVariant.CYBERPUNK)

    @Test
    @Config(sdk = [34], qualifiers = "w790dp-h884dp-xhdpi")
    fun fold_bright_wallet() = check("fold", SketchScene.FAINT_STREET, AppThemeVariant.PAPER)

    @Test
    @Config(sdk = [34], qualifiers = "w800dp-h1280dp-xhdpi")
    fun tablet_dark() = check("tablet", SketchScene.STREET, AppThemeVariant.CYBERPUNK)

    @Test
    @Config(sdk = [34], qualifiers = "w800dp-h1280dp-xhdpi")
    fun tablet_bright_wallet() = check("tablet", SketchScene.FAINT_STREET, AppThemeVariant.PAPER)

    @Test
    @Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun tablet_on_its_side_dark_wallet() = check("tablet-wide", SketchScene.FAINT_STREET, AppThemeVariant.CYBERPUNK)

    @Test
    @Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun tablet_on_its_side_bright() = check("tablet-wide", SketchScene.STREET, AppThemeVariant.PAPER)

    private fun check(
        window: String,
        scene: SketchScene,
        variant: AppThemeVariant,
    ) {
        val bare = SketchStage()
        val drawn = SketchStage().apply { ask(this, scene) }
        val stage = mutableStateOf(bare)
        compose.setContent {
            WalletTheme(themeVariant = variant) {
                Box(Modifier.fillMaxSize()) {
                    SketchGround(LocalSketch.current!!)
                    SketchStreet(stage.value)
                }
            }
        }
        val ground = shot()
        stage.value = drawn
        val street = shot()
        System.getProperty("sketch.shots")?.let { dir ->
            File(dir, "android-$window-${scene.name.lowercase()}-${variant.name.lowercase()}.png")
                .outputStream()
                .use { street.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        for (left in listOf(true, false)) {
            for (top in listOf(true, false)) {
                assertTrue("$window: nothing at left=$left top=$top", differs(ground, street, left, top))
            }
        }
    }

    private fun shot(): Bitmap {
        compose.waitForIdle()
        return compose.onRoot().captureToImage().asAndroidBitmap()
    }

    /** Looks at a quarter of the width at one side, in the upper or the lower half. */
    private fun differs(
        before: Bitmap,
        after: Bitmap,
        left: Boolean,
        top: Boolean,
    ): Boolean {
        val w = before.width / 4
        val x0 = if (left) 0 else before.width - w
        val h = before.height / 2
        val y0 = if (top) 0 else h
        return (x0 until x0 + w step 2).any { x ->
            (y0 until y0 + h step 2).any { y -> before.getPixel(x, y) != after.getPixel(x, y) }
        }
    }
}
