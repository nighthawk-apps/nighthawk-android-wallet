package com.nighthawkapps.lib.android.ui.screen.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.component.FittedLabel
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.SketchEdge
import com.nighthawkapps.lib.android.ui.design.sketch.sketchMark
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.sketch.sketchIcon

/**
 * Phones and a fold cover keep the bottom bar. A wide window uses a leading rail.
 * The companion pane waits until [NighthawkCompanionWidth] so a small tablet
 * portrait does not split into two narrow columns.
 * material3-adaptive and androidx.window are not in the version catalog, so
 * this measures the window with [BoxWithConstraints].
 */
internal val NighthawkExpandedWidth = 600.dp

/** Wallet and Settings open a second pane at this width. */
internal val NighthawkCompanionWidth = 840.dp

/** Chat shows the room list beside the open thread at this width. */
internal val NighthawkChatColumnsWidth = 1100.dp

/** Send, receive, and seed backup stay in a centered column on a wide window. */
internal val NighthawkReadableColumnWidth = 640.dp

@Composable
internal fun NighthawkAdaptiveShell(
    navController: NavController,
    notice: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showTabChrome = destinationsWithBottomBar.any { it.contentEquals(currentRoute, true) }
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= NighthawkExpandedWidth && showTabChrome
        val showBottom = showTabChrome && !useRail
        val drawn = LocalSketch.current != null
        Scaffold(
            // Transparent so the drawn ground continues under the status bar
            // and the system navigation bar. Content still respects insets.
            containerColor = if (drawn) Color.Transparent else MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
            bottomBar = {
                if (showBottom) {
                    BottomNavigation(navController = navController)
                }
            },
        ) { padding ->
            Row(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(padding),
            ) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxHeight()
                            .width(if (useRail) NavigationRailWidth else 0.dp),
                ) {
                    if (useRail) {
                        NighthawkNavigationRail(navController = navController)
                    }
                }
                Box(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                ) {
                    Column {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            content(PaddingValues())
                        }
                        // Takes its own space above the tab bar, so it never covers the page.
                        if (showTabChrome) notice()
                    }
                }
            }
        }
    }
}

private val NavigationRailWidth = 80.dp

@Composable
private fun NighthawkNavigationRail(navController: NavController) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val sketch = LocalSketch.current
    NavigationRail(
        // Starts below the first row of the screen beside it.
        modifier =
            Modifier.padding(top = dimensionResource(id = R.dimen.wallpaper_wordmark_clearance)),
        containerColor = if (sketch == null) WalletTheme.colors.navigationContainer else Color.Transparent,
        windowInsets = WindowInsets(0, 0, 0, 0),
    ) {
        navItemList.forEach { item ->
            val selected = isBottomNavItemSelected(item.route, currentRoute)
            val marker = MaterialTheme.colorScheme.primary
            // Marker is drawn on the rail's leading edge, not on the icon.
            // A short label (DEX) would otherwise pull a content-sized bar inward.
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                NavigationRailItem(
                    selected = selected,
                    onClick = { navController.navigateBottomDestination(item.route) },
                    icon = {
                        Icon(
                            painter = painterResource(id = sketchIcon(item.icon)),
                            contentDescription = null,
                        )
                    },
                    label = { FittedLabel(stringResource(id = item.title), MaterialTheme.typography.bodySmall) },
                    alwaysShowLabel = true,
                    colors =
                        NavigationRailItemDefaults.colors(
                            selectedIconColor = marker,
                            selectedTextColor = marker,
                            indicatorColor = Color.Transparent,
                            unselectedIconColor = WalletTheme.colors.navigationIcon,
                            unselectedTextColor = WalletTheme.colors.navigationIcon,
                        ),
                )
                if (selected) {
                    Box(
                        modifier =
                            Modifier.matchParentSize().then(
                                if (sketch != null) {
                                    Modifier.sketchMark(sketch, marker, SketchEdge.START)
                                } else {
                                    Modifier.drawBehind {
                                        val barHeight = size.height * 0.8f
                                        drawRect(
                                            color = marker,
                                            topLeft = Offset(0f, (size.height - barHeight) / 2f),
                                            size = Size(4.dp.toPx(), barHeight),
                                        )
                                    }
                                },
                            ),
                    )
                }
            }
        }
    }
}

internal fun NavController.navigateBottomDestination(route: String) {
    // On a page inside this tab (Receive, a DAO, ...), its tab leads back to the first page.
    if (isBottomNavItemSelected(route, currentDestination?.route) && popBackStack(route, inclusive = false)) {
        return
    }
    navigate(route) {
        graph.startDestinationRoute?.let { screenRoute ->
            popUpTo(screenRoute) {
                saveState = true
            }
        }
        launchSingleTop = true
        restoreState = true
    }
}
