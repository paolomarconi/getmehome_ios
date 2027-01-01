package ie.getmehome.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.getmehome.data.JourneyOption
import ie.getmehome.data.Time
import kotlin.math.absoluteValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What lies past the last journey on one side of the roller. */
private enum class RollerEnd { MORE, LOADING, NONE }

/**
 * The journeys around the best one, in time order. Starts with just the best; rolling (or tapping) onto either end
 * fetches a few more. The pager has a page for each journey plus one at each end, for "Earlier" and "Later".
 */
@Stable
class JourneyRoller(
    val best: JourneyOption,
    canGoEarlier: Boolean,
    private val scope: CoroutineScope,
    private val load: suspend (later: Boolean, from: JourneyOption) -> List<JourneyOption>,
) {
    private var options by mutableStateOf(listOf(best))
    private var earlier by mutableStateOf(if (canGoEarlier) RollerEnd.MORE else RollerEnd.NONE)
    private var later by mutableStateOf(RollerEnd.MORE)
    /** The side that couldn't be loaded: true = later, false = earlier. */
    var failed by mutableStateOf<Boolean?>(null)
        private set
    val pager = PagerState(currentPage = 1) { options.size + 2 }

    val selected: JourneyOption get() = options[(pager.currentPage - 1).coerceIn(options.indices)]
    val atBest: Boolean get() = selected == best

    fun optionAt(page: Int): JourneyOption? = options.getOrNull(page - 1)
    fun keyAt(page: Int): String = optionAt(page)?.let { "${it.id}@${it.leaveEpoch}" } ?: if (page == 0) "earlier" else "later"
    fun isLoading(isLater: Boolean) = (if (isLater) later else earlier) == RollerEnd.LOADING
    fun hasMore(isLater: Boolean) = (if (isLater) later else earlier) != RollerEnd.NONE

    fun rollTo(page: Int) = scope.launch { pager.animateScrollToPage(page) }
    fun rollToBest() = rollTo(options.indexOf(best) + 1)

    /** Called when the roller comes to rest: on an end, that fetches more, or rolls back when there are none. */
    fun settledOn(page: Int) {
        if (optionAt(page) != null) return
        val isLater = page > 0
        if (!hasMore(isLater)) rollTo(if (isLater) options.size else 1)
        else if (!isLoading(isLater)) fetch(isLater)
    }

    private fun setEnd(isLater: Boolean, end: RollerEnd) { if (isLater) later = end else earlier = end }

    private fun fetch(isLater: Boolean) = scope.launch {
        setEnd(isLater, RollerEnd.LOADING)
        failed = null
        val found = try {
            load(isLater, if (isLater) options.last() else options.first())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val waiting = pager.currentPage == if (isLater) options.size + 1 else 0
        setEnd(isLater, if (found != null && found.isEmpty()) RollerEnd.NONE else RollerEnd.MORE)
        if (found.isNullOrEmpty()) {
            if (found == null) failed = isLater
            if (waiting) pager.animateScrollToPage(if (isLater) options.size else 1)
            return@launch
        }
        // Rest on the nearest new journey, unless the roller has been moved away in the meantime.
        if (waiting) pager.requestScrollToPage(if (isLater) options.size + 1 else found.size)
        options = if (isLater) options + found else found + options
    }
}

/** How [option] compares with the best one, for its label: "12 min earlier", "8 min later". */
internal fun comparedWithBest(option: JourneyOption, best: JourneyOption): String {
    val min = option.arriveEpoch.floorDiv(60L) - best.arriveEpoch.floorDiv(60L)
    val gap = min.absoluteValue.let { if (it < 60) "$it min" else if (it % 60 == 0L) "${it / 60} h" else "${it / 60} h ${it % 60} min" }
    return when {
        min < 0 -> "$gap earlier"
        min > 0 -> "$gap later"
        option.leaveEpoch > best.leaveEpoch -> "Leaves later"
        else -> "Leaves earlier"
    }
}

/**
 * The roller for a plan, or null when no option needs one: walking all the way can start at any time.
 * [plan] is what the roller belongs to; a new plan starts a new roller. [leaveNow]: nothing gets there sooner than the
 * best option then, so there's no "Earlier".
 */
@Composable
fun rememberJourneyRoller(
    plan: Any?,
    options: List<JourneyOption>,
    leaveNow: Boolean,
    load: suspend (later: Boolean, from: JourneyOption) -> List<JourneyOption>,
): JourneyRoller? {
    val scope = rememberCoroutineScope()
    return remember(plan) {
        options.firstOrNull { it.rides > 0 }?.let { JourneyRoller(it, !(leaveNow && it == options.first()), scope, load) }
    }
}

/** The plan's options, with the [roller] above the one it turns. [arriveBy]: the arrival time asked for, if any. */
fun LazyListScope.journeyCards(
    options: List<JourneyOption>,
    roller: JourneyRoller?,
    arriveBy: Long?,
    card: @Composable (JourneyOption) -> Unit,
) {
    options.forEach { option ->
        if (option != roller?.best) item(key = option.id) { card(option) }
        else item(key = "roller") {
            Column {
                JourneyRollerBar(roller, arriveBy)
                val shown = roller.selected
                key(shown.id, shown.leaveEpoch) {
                    card(if (roller.atBest) shown else shown.copy(labels = listOf(comparedWithBest(shown, roller.best))))
                }
            }
        }
    }
}

@Composable
private fun JourneyRollerBar(roller: JourneyRoller, arriveBy: Long?) {
    val colors = MaterialTheme.colorScheme
    // With very large text there's only room for the times.
    val words = LocalDensity.current.fontScale <= 1.3f
    LaunchedEffect(roller) { snapshotFlow { roller.pager.settledPage }.collect(roller::settledOn) }

    BoxWithConstraints(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(16.dp)).background(colors.surfaceVariant),
    ) {
        val page = maxWidth / 3
        val height = with(LocalDensity.current) { 16.sp.toDp() + 20.sp.toDp() } + 24.dp  // its two lines of text
        // The window that the journeys roll through.
        Box(
            Modifier.align(Alignment.Center).width(page).height(height).padding(4.dp)
                .background(colors.primaryContainer, RoundedCornerShape(12.dp)),
        )
        HorizontalPager(
            state = roller.pager,
            contentPadding = PaddingValues(horizontal = page),
            beyondViewportPageCount = 1,
            flingBehavior = PagerDefaults.flingBehavior(roller.pager, PagerSnapDistance.atMost(4)),
            key = roller::keyAt,
            modifier = Modifier.fillMaxWidth().height(height),
        ) { i ->
            val option = roller.optionAt(i)
            val isLater = i > 0
            val enabled = option != null || roller.hasMore(isLater)
            val centred = roller.pager.currentPage == i
            val description = when {
                option != null -> "Leave ${Time.clock(option.leaveEpoch)}, arrive ${Time.clock(option.arriveEpoch)}"
                !enabled -> if (isLater) "No later journeys" else "No earlier journeys"
                else -> if (isLater) "Later journeys" else "Earlier journeys"
            }
            Box(
                Modifier.fillMaxSize()
                    .graphicsLayer {
                        val away = (roller.pager.currentPage - i + roller.pager.currentPageOffsetFraction).coerceIn(-1f, 1f)
                        rotationY = away * -30f
                        scaleX = 1f - 0.08f * away.absoluteValue
                        scaleY = scaleX
                    }
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = enabled) { roller.rollTo(i) }
                    .semantics {
                        contentDescription = description
                        selected = centred
                    },
                contentAlignment = Alignment.Center,
            ) {
                val color = when {
                    centred -> colors.onPrimaryContainer
                    option == null && enabled -> colors.primary
                    else -> colors.onSurfaceVariant
                }
                if (option != null) Column(Modifier.clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally) {
                    val leave = Time.clock(option.leaveEpoch)
                    val arrive = Time.clock(option.arriveEpoch)
                    Text(if (words) "Leave $leave" else leave, color = color, maxLines = 1, style = MaterialTheme.typography.bodySmall)
                    Text(if (words) "Arrive $arrive" else arrive, color = color, maxLines = 1,
                        style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                } else if (roller.isLoading(isLater)) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else Row(Modifier.clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
                    if (enabled && !isLater) Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, null, Modifier.size(20.dp), tint = color)
                    Text(
                        if (enabled) (if (isLater) "Later" else "Earlier") else if (isLater) "No later" else "No earlier",
                        color = color, maxLines = 2, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (enabled) FontWeight.Bold else null,
                    )
                    if (enabled && isLater) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = color)
                }
            }
        }
    }

    // One line about where the roller is. Always the same height, so that the card below stays still.
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val late = arriveBy != null && roller.selected.arriveEpoch > arriveBy
        val failed = roller.failed
        Text(
            when {
                failed != null -> "Couldn't get ${if (failed) "later" else "earlier"} journeys. Try again."
                late -> "Arrives after the ${Time.clock(arriveBy!!)} you asked for"
                !roller.atBest -> ""
                roller.hasMore(isLater = false) -> "Swipe or tap for earlier and later journeys"
                else -> "Swipe or tap for later journeys"
            },
            style = MaterialTheme.typography.bodySmall,
            color = if (failed != null || late) colors.error else colors.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        if (!roller.atBest) TextButton(onClick = { roller.rollToBest() }) { Text("Back to best option") }
    }
}
