package com.bikeride.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bikeride.core.common.IsoTime
import com.bikeride.core.designsystem.PillShape
import com.bikeride.core.maps.InviteQrCode
import com.bikeride.core.maps.rememberShareTextLauncher
import com.bikeride.core.model.RideStatus
import com.bikeride.core.model.RideSummary

/** Message shared to WhatsApp/SMS: works for app users (deep link) and as a typed code. */
internal fun inviteShareText(ride: RideSummary): String {
    val route = "${ride.startAddress.substringBefore(",")} → ${ride.destAddress.substringBefore(",")}"
    val headline = if (ride.status == RideStatus.IN_PROGRESS) {
        "Join my live ride \"${ride.title}\" on BikeRide 🏍 — we're on the road now!"
    } else {
        "Join my ride \"${ride.title}\" on BikeRide 🏍"
    }
    val time = IsoTime.formatLocalClockTime(ride.scheduledAtIso).takeIf { ride.status != RideStatus.IN_PROGRESS }
    return buildString {
        appendLine(headline)
        appendLine(listOfNotNull(route, time).joinToString(" · "))
        appendLine()
        appendLine("Open: bikeride://join/${ride.inviteCode}")
        append("Or in the app tap the QR icon → enter code ${ride.inviteCode}")
    }
}

/** QR + code + share link for inviting riders, also while the ride is live. */
@Composable
internal fun InviteRidersDialog(ride: RideSummary, onDismiss: () -> Unit) {
    val share = rememberShareTextLauncher()
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = { Text("Invite riders") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                InviteQrCode(content = "bikeride://join/${ride.inviteCode}", modifier = Modifier.size(200.dp))
                Text(ride.inviteCode, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    if (ride.status == RideStatus.IN_PROGRESS) {
                        "The ride is live — riders who scan or use this code join straight into the live map."
                    } else {
                        "Riders scan this QR or enter the code in the app to join."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        },
        confirmButton = {
            Button(onClick = { share(inviteShareText(ride)) }, shape = PillShape) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Share link")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
