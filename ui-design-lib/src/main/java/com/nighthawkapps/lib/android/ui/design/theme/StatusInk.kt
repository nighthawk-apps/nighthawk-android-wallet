@file:Suppress("MagicNumber")

package com.nighthawkapps.lib.android.ui.design.theme

import androidx.compose.ui.graphics.Color

/**
 * Status colors that stay readable on both dark chrome and Paper / Light.
 * Bright greens and ambers fail contrast on white, so light surfaces use
 * the same darker inks as iOS.
 */
object StatusInk {
    val successOnDark = Color(0xFF3DDC97)
    val successOnLight = Color(0xFF1E7E52)
    val warningOnDark = Color(0xFFFFB340)
    val warningOnLight = Color(0xFFB26A00)
    val dangerOnDark = Color(0xFFFF5C6C)
    val dangerOnLight = Color(0xFFB42318)
    private val liveOnDark = Color(0xFF4CAF50)
    private val idleOnDark = Color(0xFFFF9800)

    fun lightSurface(background: Color): Boolean {
        val luminance = background.red * 0.299f + background.green * 0.587f + background.blue * 0.114f
        return luminance >= 0.5f
    }

    fun success(light: Boolean): Color = if (light) successOnLight else successOnDark

    fun warning(light: Boolean): Color = if (light) warningOnLight else warningOnDark

    fun danger(light: Boolean): Color = if (light) dangerOnLight else dangerOnDark

    fun live(light: Boolean): Color = if (light) successOnLight else liveOnDark

    fun idle(light: Boolean): Color = if (light) warningOnLight else idleOnDark
}
