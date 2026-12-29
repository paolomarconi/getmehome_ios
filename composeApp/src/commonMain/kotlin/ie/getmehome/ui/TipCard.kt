package ie.getmehome.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.data.TipJar.Status
import ie.getmehome.resources.Res
import ie.getmehome.resources.tip_coffee
import ie.getmehome.resources.tip_lunch
import ie.getmehome.resources.tip_sandwich
import org.jetbrains.compose.resources.painterResource

private val pictures = mapOf(
    "GetMeHomeSmall" to Res.drawable.tip_coffee,
    "GetMeHomeMed" to Res.drawable.tip_sandwich,
    "GetMeHomeLge" to Res.drawable.tip_lunch,
)

/** "Buy me a coffee": optional tips through the App Store that help pay for the server. */
@Composable
fun TipCard() {
    val jar = AppState.tipJar
    val tips by jar.tips.collectAsState()
    val status by jar.status.collectAsState()
    LaunchedEffect(Unit) { jar.load() }
    InfoCard("Buy me a coffee") {
        Text(
            "Get Me Home! is free and has no ads, but the server behind it costs money every month. If the app helps " +
                "you get home, a small tip keeps it running. Tips are optional and don't unlock anything; everyone " +
                "gets every feature.",
            style = MaterialTheme.typography.bodyMedium,
        )
        when (val s = status) {
            Status.Idle, Status.Loading -> Text("Loading tips…", style = MaterialTheme.typography.bodySmall)
            is Status.Unavailable -> Text(s.reason, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            else -> {
                tips.forEach { tip ->
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        pictures[tip.productId]?.let { Image(painterResource(it), contentDescription = null, Modifier.size(56.dp)) }
                        Text(tip.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        Button(
                            onClick = { jar.buy(tip) },
                            enabled = s != Status.Paying,
                            modifier = Modifier.semantics { contentDescription = "${tip.title}, ${tip.price}" },
                        ) { Text(tip.price) }
                    }
                }
                when (s) {
                    Status.Thanks -> Text("Thank you so much! 💚 That really helps keep the lights on.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    Status.Pending -> Text("Your tip is waiting for approval. Thank you!", style = MaterialTheme.typography.bodyMedium)
                    is Status.Problem -> Text(s.message, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                    else -> Unit
                }
                Text("Payments are handled by Apple; Get Me Home! never sees your card details.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
