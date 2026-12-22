package com.nighthawkapps.lib.android.ui.splash

import com.nighthawkapps.lib.android.sdk.tor.TorBootstrapUiState
import com.nighthawkapps.lib.android.ui.R

/** Bootstrap state of the network the app waits for: Nym when it carries the wallet, else Tor. */
internal data class RouteBootstrap(
    val state: TorBootstrapUiState,
    val isNym: Boolean,
) {
    val isPending: Boolean
        get() =
            state == TorBootstrapUiState.Bootstrapping ||
                state == TorBootstrapUiState.Idle ||
                state == TorBootstrapUiState.Failed

    val isFailed: Boolean get() = state == TorBootstrapUiState.Failed

    val labelRes: Int?
        get() =
            when (state) {
                TorBootstrapUiState.Bootstrapping,
                TorBootstrapUiState.Idle,
                -> if (isNym) R.string.splash_nym_bootstrapping else R.string.splash_tor_bootstrapping

                TorBootstrapUiState.Ready -> if (isNym) R.string.splash_nym_ready else R.string.splash_tor_ready

                TorBootstrapUiState.Failed -> if (isNym) R.string.splash_nym_failed else R.string.splash_tor_failed

                TorBootstrapUiState.Disabled -> null
            }

    companion object {
        fun of(
            nym: TorBootstrapUiState,
            tor: TorBootstrapUiState,
        ): RouteBootstrap =
            if (nym != TorBootstrapUiState.Disabled) {
                RouteBootstrap(nym, isNym = true)
            } else {
                RouteBootstrap(tor, isNym = false)
            }
    }
}
