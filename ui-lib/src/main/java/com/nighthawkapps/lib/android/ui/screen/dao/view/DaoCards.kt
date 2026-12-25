@file:Suppress("TooManyFunctions")

package com.nighthawkapps.lib.android.ui.screen.dao.view

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.ui.R
import com.nighthawkapps.lib.android.ui.common.copySensitiveToClipboard
import com.nighthawkapps.lib.android.ui.design.component.BodyMedium
import com.nighthawkapps.lib.android.ui.design.component.BodySmall
import com.nighthawkapps.lib.android.ui.design.component.NighthawkCard
import com.nighthawkapps.lib.android.ui.design.component.TitleMedium
import com.nighthawkapps.lib.android.ui.design.sketch.LocalSketch
import com.nighthawkapps.lib.android.ui.design.theme.WalletTheme
import com.nighthawkapps.lib.android.ui.screen.dao.viewmodel.DaoViewModel

/** Rounded, outlined block used for DAOs, proposals, the treasury and tokens. */
@Composable
internal fun DaoCard(
    onClick: (() -> Unit)? = null,
    highlight: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    NighthawkCard(
        corner = 12.dp,
        color = MaterialTheme.colorScheme.surface.copy(alpha = if (LocalSketch.current == null) CARD_ALPHA else 1f),
        border = if (highlight) MaterialTheme.colorScheme.primary else WalletTheme.colors.divider,
        modifier =
            Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

@Composable
internal fun DaoPill(
    text: String,
    highlight: Boolean,
) {
    val color = if (highlight) MaterialTheme.colorScheme.primary else WalletTheme.colors.secondaryTitleText
    NighthawkCard(
        corner = PillCorner,
        color = MaterialTheme.colorScheme.background.copy(alpha = 0f),
        border = color,
        modifier = Modifier.padding(top = 4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
        )
    }
}

/** Buttons side by side; one that does not fit moves to the next line whole. */
@Composable
internal fun DaoButtons(content: @Composable () -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

/** Secondary small text: hints, captions and supporting lines. */
@Composable
internal fun DaoHint(text: String) {
    BodySmall(text = text, color = WalletTheme.colors.secondaryTitleText)
}

@Composable
internal fun DaoTextButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick, enabled = enabled) { Text(text) }
}

/** A titled section that opens and closes. */
@Composable
internal fun DaoDisclosure(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 12.dp),
        ) {
            TitleMedium(text = title, modifier = Modifier.weight(1f))
            Icon(
                imageVector = if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = WalletTheme.colors.secondaryTitleText,
            )
        }
        if (open) Column(content = content)
    }
}

@Composable
internal fun DetailLine(
    label: String,
    value: String,
) {
    Column {
        DaoHint(label)
        BodyMedium(text = value)
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
internal fun CopyableDetailLine(
    context: Context,
    label: String,
    value: String,
) {
    Column {
        DaoHint(label)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable { copyToClipboard(context, label, value) },
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f, fill = false),
                maxLines = 1,
                overflow = TextOverflow.MiddleEllipsis,
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = Icons.Filled.ContentCopy,
                contentDescription = stringResource(R.string.ns_dao_copy_cd, label),
                modifier = Modifier.size(14.dp),
                tint = WalletTheme.colors.secondaryTitleText,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

private fun copyToClipboard(
    context: Context,
    label: String,
    value: String,
) {
    context.copySensitiveToClipboard(value, label)
    Toast.makeText(context, context.getString(R.string.ns_dao_copied, label), Toast.LENGTH_SHORT).show()
}

@Composable
internal fun DaoLoading(height: Int = 120) {
    Box(modifier = Modifier.fillMaxWidth().height(height.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
internal fun DaoMessage(text: String) {
    BodyMedium(text = text, textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth())
}

/** Progress and result of an import or token action. Transactions report inside their flow. */
@Composable
internal fun ActionResultBanner(
    busy: Boolean,
    result: DaoViewModel.ActionResult?,
    onDismiss: () -> Unit,
) {
    Column(modifier = Modifier.padding(top = 12.dp)) {
        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(10.dp))
                BodySmall(text = stringResource(R.string.ns_dao_working))
            }
        } else if (result != null) {
            val error = result is DaoViewModel.ActionResult.Error
            val text =
                when (result) {
                    is DaoViewModel.ActionResult.Success -> result.message
                    is DaoViewModel.ActionResult.Error -> result.message
                }
            val foreground = if (error) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSecondary
            Snackbar(
                action = {
                    TextButton(onClick = onDismiss) {
                        Text(stringResource(R.string.ns_dao_dismiss), color = foreground)
                    }
                },
                containerColor = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary,
            ) { Text(text, color = foreground) }
        }
    }
}

private const val CARD_ALPHA = 0.6f

/** Half the height of a pill or more, so its ends are round. */
private val PillCorner = 50.dp
