package com.nighthawkapps.lib.android.ui.screen.home.model

import android.content.Context
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiAmountFormatter
import com.nighthawkapps.lib.android.sdk.wallet.DarkfiSyncStatus
import com.nighthawkapps.lib.android.ui.R

data class WalletDisplayValues(
    val progress: com.nighthawkapps.lib.android.sdk.wallet.DarkfiPercent,
    val balanceAmountText: String,
    val statusText: String,
    val fiatCurrencyAmountState: HomeFiatConversionRateState,
    val fiatCurrencyAmountText: String,
) {
    companion object {
        @Suppress("MagicNumber", "LongMethod")
        fun getNextValues(
            context: Context,
            walletSnapshot: WalletSnapshot,
            updateAvailable: Boolean,
        ): WalletDisplayValues {
            var progress = com.nighthawkapps.lib.android.sdk.wallet.DarkfiPercent.ZERO_PERCENT
            var statusText = context.getString(R.string.ns_connecting)
            val fiatCurrencyAmountState = HomeFiatConversionRateState.Unavailable
            val fiatCurrencyAmountText =
                context.getString(R.string.fiat_currency_conversion_rate_unavailable)

            when (walletSnapshot.status) {
                DarkfiSyncStatus.SYNCING,
                DarkfiSyncStatus.SCANNING,
                DarkfiSyncStatus.REORG_DETECTED -> {
                    val progressPercent = (walletSnapshot.progress.decimal * 100)
                    progress = walletSnapshot.progress
                    statusText =
                        when (progressPercent) {
                            0f -> {
                                context.getString(R.string.ns_preparing_scan)
                            }

                            100f -> {
                                context.getString(R.string.ns_finalizing)
                            }

                            else -> {
                                context.getString(
                                    R.string.ns_syncing_wallet,
                                    progressPercent,
                                )
                            }
                        }
                }

                DarkfiSyncStatus.SYNCED -> {
                    statusText =
                        if (updateAvailable) {
                            context.getString(R.string.home_status_update)
                        } else {
                            context.getString(R.string.ns_enhancing)
                        }
                }

                // Handshake only: no scan has started, so do not claim "Preparing to scan".
                DarkfiSyncStatus.CONNECTING,
                DarkfiSyncStatus.RETRYING -> {
                    progress = walletSnapshot.progress
                    statusText = context.getString(R.string.ns_connecting)
                }

                DarkfiSyncStatus.DISCONNECTED,
                DarkfiSyncStatus.ERROR,
                DarkfiSyncStatus.PROTO_MISMATCH -> {
                    statusText =
                        if (walletSnapshot.isOmrHalted) {
                            context.getString(R.string.ns_sync_unifomr_fallback)
                        } else {
                            context.getString(
                                R.string.home_status_error,
                                context.getString(R.string.home_status_error_connection),
                            )
                        }
                }

                DarkfiSyncStatus.STOPPED -> {
                    statusText = context.getString(R.string.home_status_stopped)
                }
            }

            walletSnapshot.walletError?.let {
                statusText =
                    context.getString(
                        R.string.home_status_error,
                        WalletErrorUi.userFacingDetail(
                            error = it,
                            connectionFallback = context.getString(R.string.home_status_error_connection),
                            unknownFallback = context.getString(R.string.home_status_error_unknown),
                        ),
                    )
            }

            val balanceText =
                DarkfiAmountFormatter.formatAtomic(walletSnapshot.confirmedBalanceAtomic)

            return WalletDisplayValues(
                progress = progress,
                balanceAmountText = balanceText,
                statusText = statusText,
                fiatCurrencyAmountState = fiatCurrencyAmountState,
                fiatCurrencyAmountText = fiatCurrencyAmountText,
            )
        }
    }
}
