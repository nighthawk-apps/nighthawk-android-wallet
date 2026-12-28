package com.nighthawkapps.lib.android.ui.screen.pin.view

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.authenticate
import com.nighthawkapps.lib.android.ui.screen.pin.viewmodel.PinViewModel

/** Takes what to do once the owner has confirmed. */
internal typealias SpendCheck = (() -> Unit) -> Unit

/**
 * Runs what the user confirmed. With an app PIN it asks for the PIN or the fingerprint first, as Send
 * does: a DAO payment takes coins out of the wallet too.
 */
@Composable
internal fun spendCheck(pins: PinViewModel = viewModel(LocalActivity.current as ComponentActivity)): SpendCheck {
    val activity = LocalActivity.current
    val hasPin by pins.isPinConfigured.collectAsStateWithLifecycle()
    val hasFingerprint by pins.isTouchIdOrFaceIdEnabled.collectAsStateWithLifecycle()
    var waiting by remember { mutableStateOf<(() -> Unit)?>(null) }
    val pass = {
        val confirmed = waiting
        waiting = null
        confirmed?.invoke()
        Unit
    }

    if (waiting != null) {
        Dialog(
            onDismissRequest = { waiting = null },
            properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false),
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background.copy(alpha = 1f),
            ) {
                AuthenticatePin(
                    verifyPin = pins::verifyPin,
                    onBack = { waiting = null },
                    onAuthentication = { success -> if (success) pass() },
                    pinPromptResId = R.string.enter_six_digit_pin_code,
                )
            }
        }
        LaunchedEffect(Unit) {
            if (hasFingerprint == true && pins.isBioMetricEnabledOnMobile()) {
                (activity as? FragmentActivity)?.authenticate(
                    "",
                    pins.context.getString(R.string.biometric_backup_phrase_title),
                    pass,
                )
            }
        }
    }

    return { confirmed ->
        when (hasPin) {
            true -> waiting = confirmed

            false -> confirmed()

            // Not read yet: do not let the payment through unasked.
            null -> Unit
        }
    }
}
