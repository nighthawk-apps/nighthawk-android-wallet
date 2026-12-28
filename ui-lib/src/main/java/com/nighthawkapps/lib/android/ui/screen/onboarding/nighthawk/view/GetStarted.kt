package com.nighthawkapps.lib.android.ui.screen.onboarding.nighthawk.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.design.component.BodyMedium
import com.nighthawkapps.lib.android.ui.design.component.BodySmall
import com.nighthawkapps.lib.android.ui.design.component.Card
import com.nighthawkapps.lib.android.ui.design.component.PrimaryButton
import com.nighthawkapps.lib.android.ui.design.component.TertiaryButton
import com.nighthawkapps.lib.android.ui.design.component.TitleLarge
import com.nighthawkapps.lib.android.ui.design.component.TitleMedium
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.sketchBox
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.sketch.ShowSketchScene
import com.nighthawkapps.lib.android.ui.sketch.SketchScene

@Preview
@Composable
fun ComposablePreview() {
    WalletTheme(darkTheme = false) {
        Surface {
            GetStarted(
                onCreateWallet = {},
                onRestore = {},
            )
        }
    }
}

@Composable
fun GetStarted(
    onCreateWallet: () -> Unit,
    onRestore: () -> Unit,
    createWalletError: String? = null,
    isCreatingWallet: Boolean = false,
    routeNotice: @Composable () -> Unit = {},
) {
    ShowSketchScene(SketchScene.STREET)
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        var isBackupWarningDialogShowing by remember {
            mutableStateOf(false)
        }
        Box {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (LocalSketch.current == null) {
                    Spacer(modifier = Modifier.fillMaxSize(0.1f))
                } else {
                    // The street shows above the words, never under them.
                    Spacer(modifier = Modifier.weight(STREET_SHARE))
                }
                Column(
                    modifier = Modifier.weight(1f).then(sheetOverStreet()),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Scrolls on small screens and large fonts; the buttons below stay in view.
                    Column(
                        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        TitleMedium(
                            text = stringResource(id = R.string.ns_get_started),
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(dimensionResource(id = R.dimen.text_margin)))
                        BodyMedium(
                            text = stringResource(id = R.string.ns_landing_text),
                            modifier = Modifier.fillMaxWidth(0.7f),
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(32.dp))
                        BodySmall(
                            text = stringResource(id = R.string.ns_landing_footer),
                            modifier = Modifier.fillMaxWidth(0.7f),
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(32.dp))
                        routeNotice()
                    }
                    if (isCreatingWallet) {
                        BodySmall(
                            text = stringResource(id = R.string.ns_create_wallet_fetching_birthday),
                            modifier = Modifier.fillMaxWidth(0.8f).padding(bottom = 8.dp),
                            textAlign = TextAlign.Center
                        )
                    } else if (createWalletError != null) {
                        BodySmall(
                            text = createWalletError,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.fillMaxWidth(0.8f).padding(bottom = 8.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                    PrimaryButton(
                        onClick = onCreateWallet,
                        text = stringResource(id = R.string.ns_create_wallet).uppercase(),
                        modifier =
                            Modifier.sizeIn(
                                minWidth = dimensionResource(id = R.dimen.restore_button_min_width),
                                minHeight = dimensionResource(id = R.dimen.button_height)
                            ),
                        enabled = !isCreatingWallet,
                    )
                    if (LocalSketch.current != null) Spacer(modifier = Modifier.height(8.dp))
                    TertiaryButton(
                        onClick = {
                            isBackupWarningDialogShowing = true
                        },
                        text = stringResource(id = R.string.ns_restore_from_backup).uppercase(),
                        modifier =
                            Modifier.sizeIn(
                                minWidth = dimensionResource(id = R.dimen.restore_button_min_width),
                                minHeight = dimensionResource(id = R.dimen.button_height)
                            )
                    )
                }
                Spacer(modifier = Modifier.height(dimensionResource(id = R.dimen.screen_bottom_margin)))
            }
        }

        if (isBackupWarningDialogShowing) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors =
                        CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                    elevation = CardDefaults.elevatedCardElevation(defaultElevation = 8.dp)
                ) {
                    Column(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                // With large text the buttons were outside the window.
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        TitleLarge(
                            text = stringResource(id = R.string.ns_restore_dialog_title),
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(dimensionResource(id = R.dimen.text_margin)))
                        BodyMedium(text = stringResource(id = R.string.ns_restore_dialog_body))
                        Spacer(modifier = Modifier.height(dimensionResource(id = R.dimen.text_margin)))
                        PrimaryButton(
                            onClick = {
                                isBackupWarningDialogShowing = false
                                onRestore()
                            },
                            text = stringResource(id = R.string.ns_restore_dialog_primary_action).uppercase(),
                            modifier =
                                Modifier.sizeIn(
                                    minWidth = dimensionResource(id = R.dimen.restore_button_min_width),
                                    minHeight = dimensionResource(id = R.dimen.button_height)
                                )
                        )
                        TertiaryButton(
                            onClick = {
                                isBackupWarningDialogShowing = false
                            },
                            text = stringResource(id = R.string.ns_cancel).uppercase(),
                            modifier =
                                Modifier.sizeIn(
                                    minWidth = dimensionResource(id = R.dimen.restore_button_min_width),
                                    minHeight = dimensionResource(id = R.dimen.button_height)
                                )
                        )
                    }
                }
            }
        }
    }
}

/** In the two drawn themes the words and buttons stand on a sheet of their own, over the drawing. */
@Composable
private fun sheetOverStreet(): Modifier {
    val sketch = LocalSketch.current ?: return Modifier
    return Modifier
        .padding(horizontal = 16.dp)
        .widthIn(max = SHEET_WIDTH)
        .fillMaxWidth()
        .sketchBox(
            sketch = sketch,
            line = MaterialTheme.colorScheme.outline,
            under = MaterialTheme.colorScheme.background,
            corner = 18.dp,
        ).padding(horizontal = 12.dp, vertical = 20.dp)
}

/** How much of the screen the drawing keeps above the words, next to their one part. */
private const val STREET_SHARE = 0.5f
private val SHEET_WIDTH = 560.dp
