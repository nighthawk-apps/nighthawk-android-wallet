package com.nighthawkapps.lib.android.ui.design.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonDefaults.buttonColors
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.spackle.Twig
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.sketch.sketchBox
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme

@Preview
@Composable
private fun ButtonComposablePreview() {
    WalletTheme(darkTheme = true) {
        GradientSurface {
            Column {
                PrimaryButton(onClick = { }, text = "Primary")
                SecondaryButton(onClick = { }, text = "Secondary")
                TertiaryButton(onClick = { }, text = "Tertiary")
                NavigationButton(onClick = { }, text = "Navigation")
                DottedBorderTextButton(onClick = { }, text = "Scan a payment code")
                OutlinedPrimaryButton(onClick = { }, text = "Border Button")
            }
        }
    }
}

@Composable
fun PrimaryButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
    outerPaddingValues: PaddingValues? = null,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        modifier = if (outerPaddingValues != null) modifier.padding(outerPaddingValues) else modifier,
        enabled = enabled,
        colors =
            buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(
            style = MaterialTheme.typography.bodyMedium,
            text = text,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun SecondaryButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
    outerPaddingValues: PaddingValues? = null,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        modifier = if (outerPaddingValues != null) modifier.padding(outerPaddingValues) else modifier,
        enabled = enabled,
        colors =
            buttonColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(
            style = MaterialTheme.typography.bodyMedium,
            text = text,
        )
    }
}

@Composable
fun NavigationButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
    outerPaddingValues: PaddingValues =
        PaddingValues(
            horizontal = WalletTheme.dimens.spacingDefault,
            vertical = WalletTheme.dimens.spacingSmall
        ),
) {
    Button(
        onClick = onClick,
        modifier =
            modifier.then(
                Modifier
                    .padding(outerPaddingValues)
            ),
        colors =
            buttonColors(
                containerColor = MaterialTheme.colorScheme.secondary,
                contentColor = MaterialTheme.colorScheme.onSecondary,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(style = MaterialTheme.typography.bodyMedium, text = text)
    }
}

@Composable
fun TertiaryButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
    outerPaddingValues: PaddingValues? = null,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        modifier = if (outerPaddingValues != null) modifier.padding(outerPaddingValues) else modifier,
        enabled = enabled,
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp),
        colors =
            buttonColors(
                containerColor = WalletTheme.colors.tertiary,
                contentColor = WalletTheme.colors.onTertiary,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            style = MaterialTheme.typography.bodyMedium,
            text = text,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun OutlinedPrimaryButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
    borderStroke: BorderStroke = BorderStroke(1.dp, color = MaterialTheme.colorScheme.primary)
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        border = borderStroke
    ) {
        Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun DangerousButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
    outerPaddingValues: PaddingValues? = null,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        modifier = if (outerPaddingValues != null) modifier.padding(outerPaddingValues) else modifier,
        enabled = enabled,
        colors =
            buttonColors(
                containerColor = WalletTheme.colors.dangerous,
                contentColor = WalletTheme.colors.onDangerous,
                disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        shape = RoundedCornerShape(8.dp),
    ) {
        Text(
            style = MaterialTheme.typography.bodyMedium,
            text = text,
        )
    }
}

/** The dashed outline of a scan button or a badge. The two drawn themes draw a whole line instead. */
@Composable
private fun DottedBorder(
    color: Color,
    modifier: Modifier = Modifier,
) {
    val ground = WalletTheme.colors.navigationContainer
    val sketch = LocalSketch.current
    if (sketch != null) {
        Box(modifier.sketchBox(sketch, line = color, under = ground, corner = 20.dp))
        return
    }
    val stroke = Stroke(width = 2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f))
    Canvas(modifier = modifier.background(color = ground)) {
        drawRoundRect(color = color, style = stroke, cornerRadius = CornerRadius(x = 40f))
    }
}

@Composable
fun DottedBorderTextButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
    borderColor: Color = MaterialTheme.colorScheme.primary,
    @DrawableRes startIcon: Int? = null
) {
    Box(
        modifier =
            modifier.then(
                Modifier
                    .clip(RoundedCornerShape(44))
                    .padding(2.dp)
            )
    ) {
        DottedBorder(borderColor, Modifier.matchParentSize())
        TextButton(
            onClick = onClick,
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .padding(start = 12.dp, end = 12.dp),
        ) {
            if (startIcon != null) {
                Icon(painter = painterResource(id = startIcon), contentDescription = null, tint = borderColor)
                Spacer(modifier = Modifier.width(8.dp))
            }
            BodyMedium(text = text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onBackground)
        }
    }
}

@Composable
fun DottedBorderBadge(
    text: String,
    modifier: Modifier = Modifier,
    borderColor: Color = MaterialTheme.colorScheme.primary,
    @DrawableRes startIcon: Int? = null
) {
    Box(
        modifier =
            modifier.then(
                Modifier
                    .clip(RoundedCornerShape(44))
                    .padding(2.dp)
            )
    ) {
        DottedBorder(borderColor, Modifier.matchParentSize())
        androidx.compose.foundation.layout.Row(
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (startIcon != null) {
                Icon(painter = painterResource(id = startIcon), contentDescription = null, tint = borderColor)
                Spacer(modifier = Modifier.width(8.dp))
            }
            BodyMedium(text = text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onBackground)
        }
    }
}
