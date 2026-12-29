package com.nighthawkapps.lib.android.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Resources
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import android.window.SplashScreenView
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.nighthawkapps.lib.android.global.AppWalletCoordinator
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatConnectionBridge
import com.nighthawkapps.lib.android.sdk.chat.DarkfiChatPreferences
import com.nighthawkapps.lib.android.sdk.mesh.MeshCoordinator
import com.nighthawkapps.lib.android.sdk.mesh.restoreOnResume
import com.nighthawkapps.lib.android.sdk.nym.AppNymCoordinator
import com.nighthawkapps.lib.android.sdk.tor.AppTorCoordinator
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.android.ui.common.BindCompLocalProvider
import com.nighthawkapps.lib.android.ui.common.ShortcutAction
import com.nighthawkapps.lib.android.ui.configuration.RemoteConfig
import com.nighthawkapps.lib.android.ui.design.component.ConfigurationOverride
import com.nighthawkapps.lib.android.ui.design.component.Override
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.SketchGround
import com.nighthawkapps.lib.android.ui.design.sketch.sketchBox
import com.nighthawkapps.lib.android.ui.design.theme.AppThemeVariant
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.preference.StandardPreferenceKeys
import com.nighthawkapps.lib.android.ui.preference.StandardPreferenceSingleton
import com.nighthawkapps.lib.android.ui.screen.home.view.FailedSendDialog
import com.nighthawkapps.lib.android.ui.screen.home.view.WalletRecoveryDialog
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.HomeViewModel
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.SecretState
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.WalletRecovery
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.WalletViewModel
import com.nighthawkapps.lib.android.ui.screen.onboarding.nighthawk.WrapOnBoarding
import com.nighthawkapps.lib.android.ui.screen.onboarding.nighthawk.view.OnboardingCarousel
import com.nighthawkapps.lib.android.ui.screen.onboarding.nighthawk.view.SeedBackup
import com.nighthawkapps.lib.android.ui.screen.pin.AndroidPin
import com.nighthawkapps.lib.android.ui.screen.warning.WrapNotEnoughSpace
import com.nighthawkapps.lib.android.ui.screen.warning.viewmodel.StorageCheckViewModel
import com.nighthawkapps.lib.android.ui.sketch.LocalSketchStage
import com.nighthawkapps.lib.android.ui.sketch.ShowSketchScene
import com.nighthawkapps.lib.android.ui.sketch.SketchScene
import com.nighthawkapps.lib.android.ui.sketch.SketchStage
import com.nighthawkapps.lib.android.ui.sketch.SketchStreet
import com.nighthawkapps.lib.android.ui.splash.RouteBootstrap
import com.nighthawkapps.lib.android.ui.splash.RouteNotice
import com.nighthawkapps.lib.android.work.WorkIds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import android.graphics.Color as AndroidColor

class MainActivity : FragmentActivity() {
    private val homeViewModel by viewModels<HomeViewModel>()

    val walletViewModel by viewModels<WalletViewModel>()

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    val storageCheckViewModel by viewModels<StorageCheckViewModel>()

    val configurationOverrideFlow = MutableStateFlow<ConfigurationOverride?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Required at targetSdk 35+ (Android 17 still enforces it). Without
        // this + safeDrawingPadding, chrome (PIN pad, CTAs, nav) draws under
        // system bars. API 36 removed the edge-to-edge opt-out.
        enableEdgeToEdge()

        handleIntentData()

        configureSplashScreenKeepCondition(splashScreen)
        attachSplashBuiltOnDarkFiTagline()
        attachSplashAppVersion()
        attachSplashTorStatus()

        setupUiContent()

        monitorForBackgroundSync()
        restoreMeshOnResume()
        // Keep periodic "open wallet to sync" reminders registered from saved preference.
        WorkIds.ensureSyncNotificationScheduled(application)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntentData()
    }

    private fun handleIntentData() {
        homeViewModel.intentDataUriForDeepLink = intent?.data
        homeViewModel.shortcutAction = ShortcutAction.getShortcutAction(intent?.getStringExtra(ShortcutAction.KEY_SHORT_CUT_CLICK))
        val thread =
            intent?.getStringExtra("nighthawk_chat_thread")
                ?: intent?.data?.takeIf { it.scheme == "nighthawk" && it.host == "chat" }?.getQueryParameter("thread")
        if (!thread.isNullOrBlank()) {
            homeViewModel.pendingChatThread = thread
        }
    }

    private fun configureSplashScreenKeepCondition(splashScreen: SplashScreen) {
        val start = SystemClock.elapsedRealtime().milliseconds

        splashScreen.setKeepOnScreenCondition {
            if (SPLASH_SCREEN_DELAY > Duration.ZERO) {
                val now = SystemClock.elapsedRealtime().milliseconds

                // This delay is for debug purposes only; do not enable for production usage.
                if (now - start < SPLASH_SCREEN_DELAY) {
                    return@setKeepOnScreenCondition true
                }
            }

            // Note this condition needs to be kept in sync with the condition in MainContent().
            // Tor bootstrap is NOT kept here — Compose must stay interactive for “Continue without Tor”.
            homeViewModel.configurationFlow.value == null ||
                SecretState.Loading == walletViewModel.secretState.value
        }
    }

    /**
     * Adds localized tagline on the Android 12+ splash host; legacy splash has icon-only branding.
     */
    private fun attachSplashBuiltOnDarkFiTagline() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return
        }
        window.decorView.post {
            val splashHost = findSplashScreenView(window.decorView) ?: return@post
            if (splashHost.getTag(R.id.splash_tagline_attached) != null) {
                return@post
            }
            splashHost.setTag(R.id.splash_tagline_attached, true)
            val tagline =
                TextView(this).apply {
                    text = getString(R.string.splash_built_on_darkfi)
                    setTextColor(splashTextColor(splashHost))
                    textSize = 13f
                    letterSpacing = 0.03f
                    includeFontPadding = false
                }
            val bottomPx = (resources.displayMetrics.density * 48).toInt()
            val lp =
                FrameLayout
                    .LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
                    ).apply {
                        bottomMargin = bottomPx
                    }
            splashHost.addView(tagline, lp)
        }
    }

    /** Android draws the splash before the theme is known, so its text follows the ground it stands on. */
    private fun splashTextColor(splashHost: View): Int {
        val ground = (splashHost.background as? ColorDrawable)?.color ?: AndroidColor.BLACK
        val light = Color(ground).luminance() > LIGHT_GROUND
        val text = if (light) R.color.splash_tagline_text_paper else R.color.splash_tagline_text
        return ContextCompat.getColor(this, text)
    }

    /** Android 12 and later draw the splash themselves, so Paper leaves word for the next start. */
    private fun keepSplashFor(variant: AppThemeVariant) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setSplashScreenTheme(
                if (variant == AppThemeVariant.PAPER) R.style.Theme_App_Starting_Paper else Resources.ID_NULL,
            )
        }
    }

    /**
     * App version at bottom-center of the Android 12+ splash host (N-U1).
     */
    private fun attachSplashAppVersion() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return
        }
        window.decorView.post {
            val splashHost = findSplashScreenView(window.decorView) ?: return@post
            if (splashHost.findViewById<TextView>(R.id.splash_app_version) != null) {
                return@post
            }
            val versionName =
                runCatching {
                    packageManager.getPackageInfo(packageName, 0).versionName
                }.getOrNull()
                    .orEmpty()
                    .ifBlank { return@post }
            val versionView =
                TextView(this).apply {
                    id = R.id.splash_app_version
                    text = getString(R.string.splash_app_version, versionName)
                    setTextColor(splashTextColor(splashHost))
                    textSize = 12f
                    letterSpacing = 0.02f
                    includeFontPadding = false
                }
            val bottomPx = (resources.displayMetrics.density * 24).toInt()
            val lp =
                FrameLayout
                    .LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
                    ).apply {
                        bottomMargin = bottomPx
                    }
            splashHost.addView(versionView, lp)
        }
    }

    /**
     * Shows Tor bootstrap progress on the splash screen.
     * Kept in sync with [AppTorCoordinator.bootstrapState].
     */
    private fun attachSplashTorStatus() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return
        }
        window.decorView.post {
            val splashHost = findSplashScreenView(window.decorView) ?: return@post
            val existing = splashHost.findViewById<TextView>(R.id.splash_tor_status)
            val statusView =
                existing ?: TextView(this).apply {
                    id = R.id.splash_tor_status
                    setTextColor(splashTextColor(splashHost))
                    textSize = 12f
                    letterSpacing = 0.02f
                    includeFontPadding = false
                    visibility = View.GONE
                    val bottomPx = (resources.displayMetrics.density * 72).toInt()
                    val lp =
                        FrameLayout
                            .LayoutParams(
                                FrameLayout.LayoutParams.WRAP_CONTENT,
                                FrameLayout.LayoutParams.WRAP_CONTENT,
                                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
                            ).apply {
                                bottomMargin = bottomPx
                            }
                    splashHost.addView(this, lp)
                }

            fun applyState(splash: RouteBootstrap) {
                val label = splash.labelRes?.let(::getString)
                if (label == null) {
                    statusView.visibility = View.GONE
                } else {
                    statusView.visibility = View.VISIBLE
                    statusView.text = label
                }
            }
            applyState(
                RouteBootstrap.of(
                    AppNymCoordinator.bootstrapState.value,
                    AppTorCoordinator.bootstrapState.value,
                ),
            )
            lifecycleScope.launch {
                combine(
                    AppNymCoordinator.bootstrapState,
                    AppTorCoordinator.bootstrapState,
                    RouteBootstrap::of,
                ).collectLatest { applyState(it) }
            }
        }
    }

    @Composable
    private fun SplashVersionFooter() {
        val context = LocalContext.current
        val versionName =
            remember {
                runCatching {
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName
                }.getOrNull().orEmpty()
            }
        if (versionName.isBlank()) {
            return
        }
        val sketch = LocalSketch.current
        val ground = MaterialTheme.colorScheme.background
        Text(
            text = stringResource(R.string.splash_app_version, versionName),
            color =
                if (sketch == null) {
                    colorResource(R.color.splash_tagline_text)
                } else {
                    WalletTheme.colors.secondaryTitleText
                },
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .padding(top = 8.dp)
                    .then(
                        // Words never sit on the drawing itself.
                        if (sketch == null) {
                            Modifier
                        } else {
                            Modifier.sketchBox(sketch, under = ground).padding(horizontal = 10.dp, vertical = 4.dp)
                        },
                    ),
        )
    }

    @SuppressLint("NewApi")
    private fun findSplashScreenView(view: View): SplashScreenView? {
        if (view is SplashScreenView) {
            return view
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findSplashScreenView(view.getChildAt(i))?.let {
                    return it
                }
            }
        }
        return null
    }

    private fun setupUiContent() {
        setContent {
            Override(configurationOverrideFlow) {
                val themeVariant = homeViewModel.appThemeVariant.collectAsStateWithLifecycle().value
                val lightChrome =
                    themeVariant == AppThemeVariant.PAPER || themeVariant == AppThemeVariant.LIGHT
                // The two drawn themes paint one ground under everything, bars included.
                val drawn = themeVariant == AppThemeVariant.CYBERPUNK || themeVariant == AppThemeVariant.PAPER
                SideEffect {
                    enableEdgeToEdge(
                        statusBarStyle =
                            if (lightChrome) {
                                SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                            } else {
                                SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                            },
                        navigationBarStyle =
                            if (lightChrome) {
                                SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                            } else {
                                SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                            },
                    )
                    // Android paints its own scrim over a transparent bar. That
                    // hides the ground in the status and gesture areas.
                    if (drawn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        window.isNavigationBarContrastEnforced = false
                    }
                    if (drawn && Build.VERSION.SDK_INT >= 35) {
                        window.isStatusBarContrastEnforced = false
                    }
                }
                LaunchedEffect(themeVariant) { keepSplashFor(themeVariant) }
                val sketchStage = remember { SketchStage() }
                WalletTheme(themeVariant = themeVariant) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        LocalSketch.current?.let {
                            SketchGround(it)
                            SketchStreet(sketchStage)
                        }
                        Surface(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(),
                            color =
                                if (drawn) {
                                    Color.Transparent
                                } else {
                                    MaterialTheme.colorScheme.background
                                },
                            // A transparent surface has no color to match, and black is lost on the board.
                            contentColor = MaterialTheme.colorScheme.onBackground,
                        ) {
                            BindCompLocalProvider {
                                val isEnoughSpace by storageCheckViewModel.isEnoughSpace.collectAsStateWithLifecycle()
                                if (isEnoughSpace == false) {
                                    Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                                        WrapNotEnoughSpace()
                                    }
                                } else {
                                    CompositionLocalProvider(LocalSketchStage provides sketchStage) {
                                        MainContent()
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Collect so an existing (backed-up) wallet can start sync. New-wallet
            // persist does not open DarkfiWalletHandle until backup is complete.
            walletViewModel.synchronizer.collectAsStateWithLifecycle()
        }
    }

    /** [RouteNotice] while Nym or Tor connects. Skipping it lasts for this session only. */
    @Composable
    private fun PendingRouteNotice(
        route: RouteBootstrap,
        modifier: Modifier = Modifier,
    ) {
        val context = LocalContext.current.applicationContext
        val nymStartedAt by AppNymCoordinator.bootstrapStartedAtMs.collectAsStateWithLifecycle()
        val prefs = remember(context) { DarkfiChatPreferences(context) }
        val directDisabled by
            prefs.observeDisableDirectConnection().collectAsState(initial = prefs.disableDirectConnection)
        val skip = {
            if (route.isNym) {
                AppNymCoordinator.disableFromSplash(context)
            } else {
                AppTorCoordinator.disableTorFromSplash(context)
            }
            lifecycleScope.launch { AppWalletCoordinator.get(context).reloadSynchronizer() }
            DarkfiChatConnectionBridge.requestReconnect()
            Unit
        }
        RouteNotice(
            route = route,
            startedAtMs = nymStartedAt,
            onRetry = {
                if (route.isNym) {
                    AppNymCoordinator.warmStartIfEnabled(context)
                } else {
                    AppTorCoordinator.warmStartIfEnabled(context)
                }
            },
            onSkip = skip.takeUnless { directDisabled },
            modifier = modifier,
        )
    }

    @Composable
    private fun MainContent() {
        val configuration = homeViewModel.configurationFlow.collectAsStateWithLifecycle().value
        val secretState = walletViewModel.secretState.collectAsStateWithLifecycle().value

        val torState by AppTorCoordinator.bootstrapState.collectAsStateWithLifecycle()
        val nymState by AppNymCoordinator.bootstrapState.collectAsStateWithLifecycle()
        val splash = RouteBootstrap.of(nymState, torState)
        val onboardingPrefs =
            remember {
                getSharedPreferences("nighthawk_onboarding", MODE_PRIVATE)
            }
        var onboardingDone by remember {
            mutableStateOf(onboardingPrefs.getBoolean("has_completed_onboarding", false))
        }

        // Note this condition needs to be kept in sync with the condition in setupSplashScreen()
        val waitingOnWallet = null == configuration || secretState == SecretState.Loading
        // Navigation stays mounted while Nym or Tor bootstraps. A banner offers
        // a session-only skip; it does not replace the NavHost.
        if (waitingOnWallet) {
            ShowSketchScene(SketchScene.STREET)
            Box(
                modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(modifier = Modifier.padding(bottom = 24.dp)) {
                    SplashVersionFooter()
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                // Note that the deeply nested child views will probably receive arguments derived from
                // the configuration.  The CompositionLocalProvider is helpful for passing the configuration
                // to the "platform" layer, which is where the arguments will be derived from.
                CompositionLocalProvider(RemoteConfig provides configuration) {
                    when (secretState) {
                        SecretState.Loading -> {
                            // Splash / keep-on-screen condition covers Loading until wallet flow resolves
                        }

                        SecretState.NeedAuthentication -> {
                            Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                                AndroidPin(onBack = { this@MainActivity.finish() })
                            }
                        }

                        SecretState.None -> {
                            Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                                WrapOnBoarding {
                                    if (splash.isPending) PendingRouteNotice(splash)
                                }
                            }
                        }

                        is SecretState.NeedsBackup -> {
                            Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                                SeedBackup(
                                    persistableWallet = secretState.persistableWallet,
                                    onBackupComplete = { walletViewModel.persistBackupComplete() }
                                )
                            }
                        }

                        is SecretState.Ready -> {
                            Twig.info { "EndPoint ${secretState.persistableWallet.endpoint}" }
                            if (!onboardingDone) {
                                Box(modifier = Modifier.fillMaxSize().safeDrawingPadding()) {
                                    OnboardingCarousel(
                                        onComplete = {
                                            onboardingPrefs.edit().putBoolean("has_completed_onboarding", true).apply()
                                            onboardingDone = true
                                        }
                                    )
                                }
                            } else {
                                NavigationMainContent(
                                    notice = {
                                        if (splash.isPending) {
                                            PendingRouteNotice(
                                                splash,
                                                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
                                            )
                                        }
                                    },
                                )
                                walletViewModel.failedSend.collectAsStateWithLifecycle().value?.let { failed ->
                                    FailedSendDialog(failed) { walletViewModel.onFailedSendSeen(failed.rawId) }
                                }
                                val recovery = walletViewModel.walletRecovery
                                WalletRecoveryDialog(
                                    state =
                                        recovery.state
                                            .collectAsStateWithLifecycle(WalletRecovery.State.NotNeeded)
                                            .value,
                                    onConfirm = recovery::start,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun restoreMeshOnResume() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                val meshOn =
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        MeshCoordinator.bind(this@MainActivity)
                        val prefs = StandardPreferenceSingleton.getInstance(this@MainActivity)
                        val enabled = StandardPreferenceKeys.IS_NIGHTHAWK_MESH_ENABLED.getValue(prefs)
                        val alwaysOn = StandardPreferenceKeys.IS_NIGHTHAWK_MESH_ALWAYS_ON.getValue(prefs)
                        MeshCoordinator.setAlwaysOn(alwaysOn)
                        MeshCoordinator.setGatewayOptIn(false)
                        enabled
                    }
                if (meshOn) {
                    MeshCoordinator.restoreOnResume(this@MainActivity)
                }
            }
        }
    }

    private fun monitorForBackgroundSync() {
        val isEnableBackgroundSyncFlow =
            run {
                val homeViewModel by viewModels<HomeViewModel>()
                val isSecretReadyFlow = walletViewModel.secretState.map { it is SecretState.Ready }
                val isBackgroundSyncEnabledFlow = homeViewModel.isBackgroundSyncEnabled.filterNotNull()

                isSecretReadyFlow.combine(isBackgroundSyncEnabledFlow) { isSecretReady, isBackgroundSyncEnabled ->
                    isSecretReady && isBackgroundSyncEnabled
                }
            }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                isEnableBackgroundSyncFlow.collect { isEnableBackgroundSync ->
                    if (isEnableBackgroundSync) {
                        WorkIds.enableBackgroundSynchronization(application)
                    } else {
                        WorkIds.disableBackgroundSynchronization(application)
                    }
                }
            }
        }
    }

    companion object {
        @VisibleForTesting
        internal val SPLASH_SCREEN_DELAY = 0.seconds

        private const val LIGHT_GROUND = 0.5f
    }
}
