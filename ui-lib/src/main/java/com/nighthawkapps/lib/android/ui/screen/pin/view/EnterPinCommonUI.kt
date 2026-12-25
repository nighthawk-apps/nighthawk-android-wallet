package com.nighthawkapps.lib.android.ui.screen.pin.view

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.WALLET_PASSWORD_LENGTH
import com.nighthawkapps.lib.android.ui.design.component.BodyMedium
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.Sketch
import com.nighthawkapps.lib.android.ui.design.sketch.sketchBox
import com.nighthawkapps.lib.android.ui.design.sketch.sketchRing
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.screen.send.nighthawk.model.NumberPadValueTypes
import com.nighthawkapps.lib.android.ui.screen.send.nighthawk.model.passwordPadKeys
import com.nighthawkapps.lib.android.ui.sketch.ShowSketchScene
import com.nighthawkapps.lib.android.ui.sketch.SketchScene
import com.nighthawkapps.lib.android.ui.sketch.sketchIcon

@Preview
@Composable
fun EnterPinCommonUIPreview() {
    WalletTheme(darkTheme = false) {
        Surface {
            EnterPinCommonUI(incorrectPassword = false, enteredPassword = "11", message = "Enter Six Digit Pin", onKeyPressed = {})
        }
    }
}

@Composable
fun EnterPinCommonUI(
    incorrectPassword: Boolean,
    enteredPassword: String,
    message: String,
    onKeyPressed: (NumberPadValueTypes) -> Unit
) {
    val sketch = LocalSketch.current
    if (sketch != null) {
        // The street shows above the card, and the pad stays in reach of a thumb.
        ShowSketchScene(SketchScene.STREET)
        Column(modifier = Modifier.fillMaxWidth()) {
            Spacer(modifier = Modifier.weight(1f))
            PinPad(
                incorrectPassword = incorrectPassword,
                enteredPassword = enteredPassword,
                message = message,
                onKeyPressed = onKeyPressed,
                modifier =
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .widthIn(max = PIN_CARD_WIDTH)
                        .sketchBox(
                            sketch = sketch,
                            line = MaterialTheme.colorScheme.outline,
                            under = MaterialTheme.colorScheme.background,
                            corner = 18.dp,
                        ).padding(top = 20.dp, bottom = 8.dp),
                gap = { Spacer(modifier = Modifier.height(12.dp)) },
            )
        }
        return
    }
    PinPad(
        incorrectPassword = incorrectPassword,
        enteredPassword = enteredPassword,
        message = message,
        onKeyPressed = onKeyPressed,
        gap = { Spacer(modifier = Modifier.weight(1f)) },
    )
}

@Composable
private fun PinPad(
    incorrectPassword: Boolean,
    enteredPassword: String,
    message: String,
    onKeyPressed: (NumberPadValueTypes) -> Unit,
    modifier: Modifier = Modifier,
    gap: @Composable ColumnScope.() -> Unit,
) {
    val sketch = LocalSketch.current
    Column(modifier = modifier.fillMaxWidth()) {
        Icon(
            painter = painterResource(id = sketchIcon(R.drawable.ic_lock)),
            contentDescription = null,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
        Spacer(Modifier.height(dimensionResource(id = R.dimen.pageMargin)))

        Row(
            modifier =
                Modifier
                    .fillMaxWidth(.75f)
                    .align(Alignment.CenterHorizontally),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            repeat(WALLET_PASSWORD_LENGTH) { currentItemPos ->
                if (incorrectPassword) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_icon_wrong_password),
                        contentDescription = null,
                        tint = WalletTheme.colors.onBackgroundHeader
                    )
                } else {
                    Box(
                        modifier =
                            Modifier
                                .size(20.dp)
                                .then(
                                    if (sketch != null) {
                                        Modifier.pinDot(sketch, filled = currentItemPos < enteredPassword.length)
                                    } else if (currentItemPos < enteredPassword.length) {
                                        Modifier.background(color = WalletTheme.colors.onBackgroundHeader, shape = CircleShape)
                                    } else {
                                        Modifier
                                            .background(color = Color.Transparent, shape = CircleShape)
                                            .border(
                                                width = 2.dp,
                                                color = WalletTheme.colors.secondaryTitleText,
                                                shape = CircleShape
                                            )
                                    }
                                )
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(dimensionResource(id = R.dimen.pageMargin)))
        BodyMedium(text = message, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.CenterHorizontally))
        gap()
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(passwordPadKeys) {
                TextButton(
                    onClick = { onKeyPressed(it) },
                    shape = CircleShape
                ) {
                    Text(text = it.keyValue, fontSize = 30.sp, color = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
    }
}

private val PIN_CARD_WIDTH = 480.dp

/** A ring for each digit to come, and a full dot inside it once it is typed. */
@Composable
private fun Modifier.pinDot(
    sketch: Sketch,
    filled: Boolean,
): Modifier {
    val ink = WalletTheme.colors.onBackgroundHeader
    val ring = sketchRing(sketch, if (filled) ink else WalletTheme.colors.secondaryTitleText)
    return if (filled) ring.padding(4.dp).background(color = ink, shape = CircleShape) else ring
}
