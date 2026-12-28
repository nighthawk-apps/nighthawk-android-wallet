package com.nighthawkapps.lib.android.ui.screen.send.nighthawk.view

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.LottieConstants
import com.airbnb.lottie.compose.rememberLottieComposition
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.component.BodyMedium
import com.nighthawkapps.lib.android.ui.design.component.PrimaryButton
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.screen.send.nighthawk.model.SendConfirmationState
import com.nighthawkapps.lib.android.ui.sketch.PaymentArt
import com.nighthawkapps.lib.android.ui.sketch.PaymentPhase
import com.nighthawkapps.lib.android.ui.sound.NighthawkSounds

@Preview
@Composable
fun SendConfirmationPreview() {
    WalletTheme(darkTheme = false) {
        Surface {
            SendConfirmation(sendConfirmationState = SendConfirmationState.Success, onCancel = {
            }, onTryAgain = {}, onDone = {} /*, onMoreDetails = {}*/)
        }
    }
}

@Composable
fun SendConfirmation(
    sendConfirmationState: SendConfirmationState,
    onCancel: () -> Unit,
    onTryAgain: () -> Unit,
    onDone: () -> Unit,
    txId: String? = null,
    errorMessage: String? = null,
    sendingSubtitle: String? = null,
    sendingCancelLabel: String? = null,
    canTryAgain: Boolean = true,
) {
    val context = LocalContext.current
    val sent = sendConfirmationState is SendConfirmationState.Success
    LaunchedEffect(sent) {
        if (sent) {
            NighthawkSounds.sent(context)
        }
    }
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(dimensionResource(id = R.dimen.screen_standard_margin))
    ) {
        val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(sendConfirmationState.animRes))

        Spacer(modifier = Modifier.height(40.dp))
        BodyMedium(
            text = stringResource(id = sendConfirmationState.titleResId),
            textAlign = TextAlign.Center,
            modifier = Modifier.align(Alignment.CenterHorizontally),
            color = WalletTheme.colors.secondaryTitleText
        )
        if (sendConfirmationState is SendConfirmationState.Sending && !sendingSubtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(WalletTheme.dimens.spacingSmall))
            BodyMedium(
                text = sendingSubtitle,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.CenterHorizontally),
                color = WalletTheme.colors.secondaryTitleText,
            )
        }
        if (sendConfirmationState is SendConfirmationState.Success) {
            Spacer(modifier = Modifier.height(WalletTheme.dimens.spacingSmall))
            BodyMedium(
                text = stringResource(id = R.string.ns_broadcasted_subtitle),
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.CenterHorizontally),
                color = WalletTheme.colors.secondaryTitleText,
            )
            if (!txId.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(WalletTheme.dimens.spacingSmall))
                BodyMedium(
                    text = stringResource(id = R.string.send_tx_id_format, txId),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                    color = WalletTheme.colors.secondaryTitleText,
                )
            }
        }
        if (!errorMessage.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(WalletTheme.dimens.spacingSmall))
            BodyMedium(
                text = errorMessage,
                textAlign = TextAlign.Center,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 160.dp)
                        .verticalScroll(rememberScrollState()),
                color = WalletTheme.colors.dangerous,
            )
        }
        Spacer(modifier = Modifier.weight(1f))

        val sketch = LocalSketch.current
        if (sketch != null && !sketch.plain) {
            PaymentArt(
                sketch = sketch,
                phase = sendConfirmationState.phase,
                modifier = Modifier.align(Alignment.CenterHorizontally).height(250.dp),
            )
        } else {
            LottieAnimation(
                composition = composition,
                iterations =
                    if (sendConfirmationState is SendConfirmationState.Sending) {
                        LottieConstants.IterateForever
                    } else {
                        1
                    },
                modifier =
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .height(250.dp)
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        when (sendConfirmationState) {
            SendConfirmationState.Failed -> {
                val label = if (canTryAgain) R.string.ns_try_again else R.string.ns_close
                PrimaryButton(
                    onClick = if (canTryAgain) onTryAgain else onCancel,
                    text = stringResource(id = label).uppercase(),
                    modifier =
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .sizeIn(
                                minWidth = dimensionResource(id = R.dimen.button_min_width),
                                minHeight = dimensionResource(id = R.dimen.button_height)
                            ),
                )

                if (canTryAgain) {
                    TextButton(
                        onClick = onCancel,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    ) {
                        BodyMedium(
                            text = stringResource(id = R.string.ns_cancel).uppercase(),
                            color = WalletTheme.colors.onBackgroundHeader,
                        )
                    }
                }
            }

            SendConfirmationState.Sending -> {
                PrimaryButton(
                    onClick = onCancel,
                    text = sendingCancelLabel ?: stringResource(id = R.string.ns_cancel).uppercase(),
                    modifier =
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .sizeIn(
                                minWidth = dimensionResource(id = R.dimen.button_min_width),
                                minHeight = dimensionResource(id = R.dimen.button_height)
                            ),
                )
            }

            is SendConfirmationState.Success -> {
                PrimaryButton(
                    onClick = onDone,
                    text = stringResource(id = R.string.ns_done).uppercase(),
                    modifier =
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .sizeIn(
                                minWidth = dimensionResource(id = R.dimen.button_min_width),
                                minHeight = dimensionResource(id = R.dimen.button_height)
                            ),
                )

                /*TextButton(
                    onClick = { onMoreDetails(sendConfirmationState.id) },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    BodyMedium(text = stringResource(id = R.string.ns_more_details).uppercase(), color = WalletTheme.colors.onBackgroundHeader)
                }*/
            }
        }
    }
}

private val SendConfirmationState.phase: PaymentPhase
    get() =
        when (this) {
            SendConfirmationState.Sending -> PaymentPhase.SENDING
            SendConfirmationState.Failed -> PaymentPhase.FAILED
            is SendConfirmationState.Success -> PaymentPhase.SENT
        }
