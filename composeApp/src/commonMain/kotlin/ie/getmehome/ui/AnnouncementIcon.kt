package ie.getmehome.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.data.JourneyOption
import ie.getmehome.data.ListedAnnouncement
import ie.getmehome.data.Time
import ie.getmehome.platform.openUrl
import ie.getmehome.platform.reduceMotion
import kotlinx.coroutines.delay

/** The time in epoch seconds, renewed every minute, so announcements come and go as they start and end. */
@Composable
private fun nowByTheMinute(): Long = produceState(Time.nowEpoch()) {
    while (true) { delay(60_000); value = Time.nowEpoch() }
}.value

/** The flashing loudhailer for a route; nothing when it has no announcement. */
@Composable
fun RouteAnnouncementIcon(routeId: String, modifier: Modifier = Modifier, size: Dp = 48.dp, onMap: Boolean = false) {
    val announcements by AppState.repo.announcements.collectAsState()
    AnnouncementIcon(announcements.forRoute(routeId, nowByTheMinute()), modifier, size, onMap)
}

@Composable
fun StopAnnouncementIcon(stopId: String, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    val announcements by AppState.repo.announcements.collectAsState()
    AnnouncementIcon(announcements.forStop(stopId, nowByTheMinute()), modifier, size)
}

/** What applies to a planned journey while you'd be on board. */
@Composable
fun journeyAnnouncements(option: JourneyOption): List<ListedAnnouncement> {
    val announcements by AppState.repo.announcements.collectAsState()
    return remember(announcements, option) { announcements.forJourney(option) }
}

/**
 * A flashing orange loudhailer that opens the announcements in a pop-up. Draws nothing when [items] is empty.
 * [onMap] puts it on a disc of its own, so it stands out from the map behind it.
 */
@Composable
fun AnnouncementIcon(items: List<ListedAnnouncement>, modifier: Modifier = Modifier, size: Dp = 48.dp, onMap: Boolean = false) {
    if (items.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    val disc = if (onMap) Modifier.shadow(2.dp, CircleShape).background(MaterialTheme.colorScheme.surface, CircleShape) else Modifier
    IconButton(onClick = { open = true }, modifier = modifier.size(size).then(disc)) {
        Icon(
            CampaignIcon,
            contentDescription = if (items.size == 1) "Service announcement" else "${items.size} service announcements",
            tint = announcementOrange(),
            modifier = Modifier.size(if (size < 40.dp) 24.dp else 28.dp).then(flashing()),
        )
    }
    if (open) AnnouncementDialog(items, onClose = { open = false })
}

/** Under one flash a second, well below what can trouble people with photosensitive epilepsy. Still with Reduce Motion on. */
@Composable
private fun flashing(): Modifier {
    if (remember { reduceMotion() }) return Modifier
    val flash = rememberInfiniteTransition(label = "announcement").animateFloat(
        initialValue = 1f, targetValue = 0.2f,
        animationSpec = infiniteRepeatable(tween(650, easing = LinearEasing), RepeatMode.Reverse), label = "flash",
    )
    return Modifier.graphicsLayer { alpha = flash.value }
}

@Composable
private fun announcementOrange(): Color = Color(if (isSystemInDarkTheme()) 0xFFFFA040 else 0xFFEF6C00)

@Composable
private fun AnnouncementDialog(items: List<ListedAnnouncement>, onClose: () -> Unit) {
    val now = remember { Time.nowEpoch() }
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(CampaignIcon, null, Modifier.size(28.dp), tint = announcementOrange())
                Spacer(Modifier.width(10.dp))
                Text(
                    if (items.size == 1) "Service announcement" else "Service announcements",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close") }
            }
        },
        text = {
            Column(
                Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items.forEachIndexed { i, (announcement, about) ->
                    if (i > 0) HorizontalDivider()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (about.isNotEmpty()) {
                            Text(about.joinToString(", "), style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary)
                        }
                        Text(announcement.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface)
                        announcement.datesText(now)?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
                        if (announcement.text.isNotEmpty()) {
                            Text(announcement.text, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface)
                        }
                        announcement.url?.let { url ->
                            TextButton(onClick = { openUrl(url) }, contentPadding = PaddingValues(0.dp)) { Text("More information") }
                        }
                    }
                }
            }
        },
        confirmButton = {},
    )
}
