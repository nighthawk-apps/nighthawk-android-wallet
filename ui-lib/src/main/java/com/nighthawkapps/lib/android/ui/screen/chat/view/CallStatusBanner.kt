package com.nighthawkapps.lib.android.ui.screen.chat.view

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nighthawkapps.lib.android.sdk.chat.call.NhCallSession

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CallStatusBanner(
    snapshot: NhCallSession.Snapshot,
    peerDisplayName: String,
    onOpenThread: () -> Unit,
    onAcceptAudio: () -> Unit,
    onAcceptVideo: () -> Unit,
    onDecline: () -> Unit,
    onEnd: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleVideo: () -> Unit,
    onDismissEnded: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusText =
        when (snapshot.phase) {
            NhCallSession.Phase.Outgoing ->
                when {
                    snapshot.peerRinging && snapshot.video -> "Ringing (video)…"
                    snapshot.peerRinging -> "Ringing…"
                    snapshot.video -> "Calling (video)…"
                    else -> "Calling…"
                }

            NhCallSession.Phase.Incoming ->
                if (snapshot.video) "Incoming video call" else "Incoming audio call"

            NhCallSession.Phase.Active ->
                if (snapshot.mediaLinked) {
                    "In call · ${snapshot.icePolicySummary}"
                } else {
                    "Connected (signaling) · ${snapshot.icePolicySummary} · media pending"
                }

            NhCallSession.Phase.Ended -> "Call ended"
            NhCallSession.Phase.Idle -> return
        }

    Surface(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp)
                .clickable(onClick = onOpenThread),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = if (snapshot.video) Icons.Filled.Videocam else Icons.Filled.Phone,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = peerDisplayName,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val metaParts = buildList {
                        snapshot.sasCode?.let { add("SAS: $it") }
                        if (snapshot.remoteCandidates.isNotEmpty()) {
                            add("ICE candidates: ${snapshot.remoteCandidates.size}")
                        }
                    }
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                when (snapshot.phase) {
                    NhCallSession.Phase.Incoming -> {
                        if (snapshot.video) {
                            Button(onClick = onAcceptVideo) {
                                Icon(Icons.Filled.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Accept video")
                            }
                            OutlinedButton(onClick = onAcceptAudio) {
                                Icon(Icons.Filled.Phone, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Audio only")
                            }
                        } else {
                            Button(onClick = onAcceptAudio) {
                                Icon(Icons.Filled.Phone, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Accept")
                            }
                        }
                        OutlinedButton(
                            onClick = onDecline,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        ) {
                            Icon(Icons.Filled.CallEnd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Decline")
                        }
                    }

                    NhCallSession.Phase.Outgoing, NhCallSession.Phase.Active -> {
                        OutlinedButton(onClick = onToggleMute) {
                            Icon(
                                imageVector = if (snapshot.muted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (snapshot.muted) "Unmute" else "Mute")
                        }
                        if (snapshot.video) {
                            OutlinedButton(onClick = onToggleVideo) {
                                Icon(
                                    imageVector = if (snapshot.videoEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (snapshot.videoEnabled) "Cam on" else "Cam off")
                            }
                        }
                        Button(
                            onClick = onEnd,
                            colors =
                                ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                        ) {
                            Icon(Icons.Filled.CallEnd, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("End")
                        }
                    }

                    NhCallSession.Phase.Ended -> {
                        TextButton(onClick = onDismissEnded) {
                            Text("Dismiss")
                        }
                    }

                    NhCallSession.Phase.Idle -> Unit
                }
            }
        }
    }
}
