package ie.getmehome.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Pull down to refresh. The spinner stays until [onRefresh] returns. The content must scroll (e.g. a LazyColumn). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Refreshable(onRefresh: suspend () -> Unit, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            scope.launch {
                refreshing = true
                // The short wait lets the spinner settle: it sticks if this turns on and off within one frame.
                try { onRefresh(); delay(300) } finally { refreshing = false }
            }
        },
        modifier = modifier.fillMaxSize(),
        content = content,
    )
}

/** Gently pulsing group of grey blocks, read out as "Loading". */
@Composable
private fun Pulse(content: @Composable () -> Unit) {
    val alpha by rememberInfiniteTransition(label = "loading").animateFloat(
        initialValue = 1f, targetValue = 0.45f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "alpha",
    )
    Column(Modifier.graphicsLayer { this.alpha = alpha }.semantics { contentDescription = "Loading" }) { content() }
}

@Composable
private fun Block(width: Dp, height: Dp, modifier: Modifier = Modifier) {
    Box(modifier.width(width).height(height).background(MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp)))
}

/** Stand-ins for [count] departure rows, the same size as the real ones so nothing jumps when they arrive. */
@Composable
fun DeparturePlaceholders(count: Int) {
    Pulse {
        repeat(count) { i ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Block(44.dp, 26.dp)
                Spacer(Modifier.width(12.dp))
                Block(if (i % 2 == 0) 130.dp else 100.dp, 16.dp)
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Block(48.dp, 16.dp)
                    Block(64.dp, 11.dp)
                }
            }
        }
    }
}

/** Stand-ins for journey options while a trip is being planned. */
@Composable
fun JourneyPlaceholders(count: Int = 2) {
    Pulse {
        repeat(count) {
            Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Block(76.dp, 22.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Block(150.dp, 24.dp)
                        Spacer(Modifier.weight(1f))
                        Block(56.dp, 18.dp)
                    }
                    Block(190.dp, 24.dp)
                    Block(220.dp, 14.dp)
                }
            }
        }
    }
}
