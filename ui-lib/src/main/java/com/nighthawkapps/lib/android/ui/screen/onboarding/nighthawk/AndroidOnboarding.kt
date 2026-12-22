package com.nighthawkapps.lib.android.ui.screen.onboarding.nighthawk

import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nighthawkapps.lib.android.ui.MainActivity
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.WalletViewModel
import com.nighthawkapps.lib.android.ui.screen.onboarding.nighthawk.view.GetStarted
import com.nighthawkapps.lib.android.ui.screen.onboarding.nighthawk.view.RestoreWallet
import com.nighthawkapps.lib.android.ui.screen.onboarding.viewmodel.OnboardingViewModel

@Composable
internal fun MainActivity.WrapOnBoarding(routeNotice: @Composable () -> Unit) {
    WrapOnBoarding(this, routeNotice)
}

@Composable
internal fun WrapOnBoarding(
    activity: ComponentActivity,
    routeNotice: @Composable () -> Unit,
) {
    val walletViewModel by activity.viewModels<WalletViewModel>()
    val onBoardingViewModel by activity.viewModels<OnboardingViewModel>()

    if (!onBoardingViewModel.isImporting.collectAsStateWithLifecycle().value) {
        val createWalletError =
            walletViewModel.newWallet.error
                .collectAsStateWithLifecycle()
                .value
        val isCreatingWallet =
            walletViewModel.newWallet.isCreating
                .collectAsStateWithLifecycle()
                .value
        GetStarted(
            onCreateWallet = { walletViewModel.newWallet.start() },
            onRestore = {
                walletViewModel.newWallet.cancel()
                onBoardingViewModel.setIsImporting(true)
            },
            createWalletError = createWalletError,
            isCreatingWallet = isCreatingWallet,
            routeNotice = routeNotice,
        )
    } else {
        RestoreWallet(activity)
    }
}
