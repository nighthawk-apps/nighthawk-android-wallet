package com.nighthawkapps.lib.android.ui.common

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.nighthawkapps.lib.android.ui.R

// ARGB colour literals.
@Suppress("MagicNumber")
private val WallpaperBase = Color(0xFF05060A)

@Suppress("MagicNumber")
private val WallpaperScrim = Color(0x80050810)

/**
 * The Cyberpunk wallpaper the activity paints under every screen. A full-screen
 * dialog has its own window, so it paints this again under its content.
 */
@Composable
fun CyberpunkWallpaper(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize().background(WallpaperBase)) {
        // Scale until the image covers the screen, pinned at the top-left
        // so the NIGHTHAWK title stays in frame.
        Image(
            painter = painterResource(R.drawable.cyberpunk_bg),
            contentDescription = null,
            alignment = Alignment.TopStart,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(WallpaperScrim))
    }
}
