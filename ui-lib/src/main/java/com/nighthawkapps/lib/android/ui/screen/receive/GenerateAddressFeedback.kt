package com.nighthawkapps.lib.android.ui.screen.receive

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.GenerateAddressFeedback
import com.nighthawkapps.lib.android.ui.screen.home.viewmodel.WalletViewModel

/** Shows a toast after each generate-new-address tap on Receive or the QR screen. */
@Composable
internal fun CollectGenerateAddressFeedback(walletViewModel: WalletViewModel) {
    val context = LocalContext.current
    LaunchedEffect(walletViewModel) {
        walletViewModel.generateAddressFeedback.collect { feedback ->
            val message =
                when (feedback) {
                    GenerateAddressFeedback.Generated -> {
                        R.string.ns_generate_new_address_done
                    }

                    GenerateAddressFeedback.LookaheadLimitReached -> {
                        R.string.ns_receive_lookahead_limit
                    }

                    GenerateAddressFeedback.ListingFailed -> {
                        R.string.ns_receive_addresses_load_failed
                    }
                }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }
}
