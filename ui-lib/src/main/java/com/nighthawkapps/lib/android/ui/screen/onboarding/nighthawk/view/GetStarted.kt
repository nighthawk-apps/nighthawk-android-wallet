package com.nighthawkapps.lib.android.ui.screen.onboarding.nighthawk.view

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
        GetStartedSheet(
            onCreateWallet = onCreateWallet,
            onRestoreRequest = { isBackupWarningDialogShowing = true },
            createWalletError = createWalletError,
            isCreatingWallet = isCreatingWallet,
            routeNotice = routeNotice,
        )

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
                                Modifier
                                    .fillMaxWidth()
                                    .sizeIn(minHeight = dimensionResource(id = R.dimen.button_height))
                        )
                        TertiaryButton(
                            onClick = {
                                isBackupWarningDialogShowing = false
                            },
                            text = stringResource(id = R.string.ns_cancel).uppercase(),
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .sizeIn(minHeight = dimensionResource(id = R.dimen.button_height))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GetStartedSheet(
    onCreateWallet: () -> Unit,
    onRestoreRequest: () -> Unit,
    createWalletError: String?,
    isCreatingWallet: Boolean,
    routeNotice: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (LocalSketch.current == null) {
            Spacer(modifier = Modifier.fillMaxHeight(TOP_GAP_SHARE))
        } else {
            // The street shows above the words, never under them.
            Spacer(modifier = Modifier.fillMaxHeight(STREET_SHARE / (STREET_SHARE + 1f)))
        }
        // Weight stays on this sheet, outside the scroll. The words and both
        // buttons share one scroll so large type is never clipped behind a button.
        BoxWithConstraints(
            modifier =
                Modifier
                    .weight(1f)
                    .then(sheetOverStreet())
        ) {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = maxHeight)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = dimensionResource(id = R.dimen.screen_bottom_margin)),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                GetStartedCopy(
                    createWalletError = createWalletError,
                    isCreatingWallet = isCreatingWallet,
                    routeNotice = routeNotice,
                )
                GetStartedActions(
                    onCreateWallet = onCreateWallet,
                    onRestoreRequest = onRestoreRequest,
                    isCreatingWallet = isCreatingWallet,
                )
            }
        }
    }
}

@Composable
private fun GetStartedCopy(
    createWalletError: String?,
    isCreatingWallet: Boolean,
    routeNotice: @Composable () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        TitleMedium(
            text = stringResource(id = R.string.ns_get_started),
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(dimensionResource(id = R.dimen.text_margin)))
        BodyMedium(
            text = stringResource(id = R.string.ns_landing_text),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(32.dp))
        BodySmall(
            text = stringResource(id = R.string.ns_landing_footer),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(32.dp))
        routeNotice()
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
    }
}

@Composable
private fun GetStartedActions(
    onCreateWallet: () -> Unit,
    onRestoreRequest: () -> Unit,
    isCreatingWallet: Boolean,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        PrimaryButton(
            onClick = onCreateWallet,
            text = stringResource(id = R.string.ns_create_wallet).uppercase(),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .sizeIn(minHeight = dimensionResource(id = R.dimen.button_height)),
            enabled = !isCreatingWallet,
        )
        if (LocalSketch.current != null) Spacer(modifier = Modifier.height(8.dp))
        TertiaryButton(
            onClick = onRestoreRequest,
            text = stringResource(id = R.string.ns_restore_from_backup).uppercase(),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .sizeIn(minHeight = dimensionResource(id = R.dimen.button_height))
        )
    }
}

/** Words and buttons stay inset; the two drawn themes also stand them on a sheet over the drawing. */
@Composable
private fun sheetOverStreet(): Modifier {
    val inset =
        Modifier
            .padding(horizontal = 16.dp)
            .widthIn(max = SHEET_WIDTH)
            .fillMaxWidth()
    val sketch = LocalSketch.current ?: return inset
    return inset
        .sketchBox(
            sketch = sketch,
            line = MaterialTheme.colorScheme.outline,
            under = MaterialTheme.colorScheme.background,
            corner = 18.dp,
        ).padding(horizontal = 12.dp, vertical = 20.dp)
}

/** How much of the screen the drawing keeps above the words, next to their one part. */
private const val STREET_SHARE = 0.5f
private const val TOP_GAP_SHARE = 0.1f
private val SHEET_WIDTH = 560.dp
