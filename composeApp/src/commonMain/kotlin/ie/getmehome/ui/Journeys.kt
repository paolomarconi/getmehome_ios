package ie.getmehome.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ie.getmehome.AppState
import ie.getmehome.Navigator
import ie.getmehome.Screen
import ie.getmehome.data.JourneyPoint
import ie.getmehome.data.LatLon
import ie.getmehome.data.MapBox
import ie.getmehome.data.PlanResult
import ie.getmehome.data.SavedJourney
import ie.getmehome.data.Time
import ie.getmehome.data.TimeMode
import ie.getmehome.platform.TransitMap
import ie.getmehome.platform.describePlace
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** How far ahead a journey can be planned (the server's limit). */
private const val PLAN_AHEAD_DAYS = 14
private const val DAY_MS = 86_400_000L

// ---- Saved page rows ---------------------------------------------------------------------------------------

/** One saved journey: tap to plan it, ⋮ to edit or delete it. */
@Composable
fun JourneyRow(journey: SavedJourney, nav: Navigator) {
    val city by AppState.prefs.activeCity.collectAsState()
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    Row(
        Modifier.fillMaxWidth().clickable { nav.planJourney(journey) }.padding(start = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(DirectionsIcon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(journey.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    "${journey.from.title} → ${journey.to?.title ?: "?"}".takeIf { journey.name.isNotBlank() },
                    journey.whenText(),
                    journey.modes.sortedBy { it.ordinal }.joinToString(", ") { city.planModeLabel(it) }.ifEmpty { null },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(onClick = { nav.planJourney(journey) }) { Text("Plan") }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Options for ${journey.title}") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Edit") }, leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                    onClick = { menu = false; nav.open(Screen.EditJourney(journey)) })
                DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                    onClick = { menu = false; confirmDelete = true })
            }
        }
    }
    if (confirmDelete) DeleteJourneyDialog(journey, onDismiss = { confirmDelete = false }, onDelete = {
        confirmDelete = false
        AppState.prefs.deleteJourney(journey.id)
    })
}

/** A row ending a list on the Saved page, such as "Plan a journey". */
@Composable
fun AddRow(text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(14.dp))
        Text(text, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun DeleteJourneyDialog(journey: SavedJourney, onDismiss: () -> Unit, onDelete: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete \"${journey.title}\"?") },
        text = { Text("This removes the saved journey. Your saved places and home aren't affected.") },
        confirmButton = { TextButton(onClick = onDelete) { Text("Delete") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Keep") } },
    )
}

// ---- Editor ------------------------------------------------------------------------------------------------

/** Choose where from and to, when, and by what, then plan the journey or save it. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun JourneyEditor(journey: SavedJourney, nav: Navigator) {
    val prefs = AppState.prefs
    val city by prefs.activeCity.collectAsState()
    val saved by prefs.journeys.collectAsState()
    val isSaved = saved.any { it.id == journey.id }
    var draft by remember { mutableStateOf(journey) }
    var pickingStart by remember { mutableStateOf<Boolean?>(null) }  // the end being chosen: true start, false destination
    var pickingOnMap by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun setPoint(p: JourneyPoint) {
        draft = if (pickingStart == true) draft.copy(from = p) else draft.copy(to = p)
        pickingStart = null
        pickingOnMap = false
    }

    // A spot pressed on the map gets its street address as its name, when one can be found.
    LaunchedEffect(draft.from, draft.to) {
        suspend fun name(p: JourneyPoint) = describePlace(LatLon(p.lat, p.lon))?.let { p.copy(label = it) }
        val (from, to) = draft.from to draft.to
        if (from.label == JourneyPoint.MAP_SPOT) name(from)?.let { if (draft.from == from) draft = draft.copy(from = it) }
        if (to?.label == JourneyPoint.MAP_SPOT) name(to)?.let { if (draft.to == to) draft = draft.copy(to = it) }
    }

    val picking = pickingStart
    val pickTitle = if (picking == true) "Start from" else "Going to"
    if (picking != null && pickingOnMap) {
        MapPointPicker(pickTitle, if (picking) draft.from else draft.to, nav, onBack = { pickingOnMap = false }, onPick = ::setPoint)
        return
    }

    val chosen = Time.local(draft.timeEpoch)
    fun setTime(date: LocalDate = chosen.date, clock: LocalTime = chosen.time) {
        draft = draft.copy(timeEpoch = Time.epoch(date, clock))
    }

    Column(Modifier.fillMaxSize()) {
        TitleBar(if (isSaved) "Edit journey" else "Plan a journey", onBack = nav::back) {
            if (isSaved) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "Delete journey") }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        PointField("From", draft.from) { pickingStart = true }
                        HorizontalDivider(Modifier.padding(start = 16.dp))
                        PointField("To", draft.to) { pickingStart = false }
                    }
                    IconButton(enabled = draft.to != null, onClick = { draft.to?.let { draft = draft.copy(from = it, to = draft.from) } }) {
                        Icon(SwapIcon, contentDescription = "Swap start and destination")
                    }
                }
            }

            FieldTitle("When")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                TimeMode.entries.forEachIndexed { i, m ->
                    SegmentedButton(
                        selected = draft.timeMode == m,
                        onClick = { draft = draft.copy(timeMode = m) },
                        shape = SegmentedButtonDefaults.itemShape(i, TimeMode.entries.size),
                        icon = {},
                    ) { FitText(m.label, style = MaterialTheme.typography.labelLarge) }
                }
            }
            if (draft.timeMode != TimeMode.NOW) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(onClick = { pickDate = true }, label = { Text(Time.dateText(chosen.date)) },
                        leadingIcon = { Icon(Icons.Filled.DateRange, contentDescription = "Date") })
                    AssistChip(onClick = { pickTime = true }, label = { Text(Time.clock(draft.timeEpoch)) },
                        leadingIcon = { Icon(ClockIcon, contentDescription = "Time") })
                }
                val next = draft.effectiveTime()
                if (next != null && next != draft.timeEpoch) {
                    FinePrint("That time has passed, so ${Time.whenText(next)} will be used. " +
                        "Saved journeys always move on to the next day like this.")
                }
            }

            FieldTitle("Travel by")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val all = city.modes.toSet()
                val on = draft.modes.ifEmpty { all }
                city.modes.forEach { m ->
                    FilterChip(
                        selected = m in on,
                        onClick = {
                            val next = if (m in on) on - m else on + m
                            if (next.isNotEmpty()) draft = draft.copy(modes = if (next == all) emptySet() else next)
                        },
                        label = { Text(city.planModeLabel(m)) },
                        leadingIcon = if (m in on) ({ Icon(Icons.Filled.Check, contentDescription = null, Modifier.size(18.dp)) }) else null,
                    )
                }
            }
            FinePrint("Walking is always included. At least one kind of transport stays on.")

            OutlinedTextField(
                value = draft.name,
                onValueChange = { draft = draft.copy(name = it.take(40)) },
                label = { Text("Name (optional), e.g. To work") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(enabled = draft.to != null, modifier = Modifier.weight(1f),
                    onClick = { prefs.saveJourney(draft); nav.back() }) { Text(if (isSaved) "Save changes" else "Save") }
                Button(enabled = draft.to != null, modifier = Modifier.weight(1f),
                    onClick = { if (isSaved) prefs.saveJourney(draft); nav.planJourney(draft) }) { Text("Plan") }
            }
            if (draft.to == null) FinePrint("Choose where you're going to plan or save the journey.")
        }
    }

    if (picking != null) {
        PointPickerDialog(pickTitle, onDismiss = { pickingStart = null }, onMap = { pickingOnMap = true }, onPick = ::setPoint)
    }
    if (pickDate) {
        val today = Time.local(Time.nowEpoch()).date
        val days = today.toEpochDays()..Time.plusDays(today, PLAN_AHEAD_DAYS).toEpochDays()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = chosen.date.toEpochDays() * DAY_MS,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis / DAY_MS in days
                override fun isSelectableYear(year: Int) = year in today.year..Time.plusDays(today, PLAN_AHEAD_DAYS).year
            },
        )
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { setTime(date = LocalDate.fromEpochDays(it / DAY_MS)) }
                    pickDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickDate = false }) { Text("Cancel") } },
        ) { DatePicker(state) }
    }
    if (pickTime) {
        val state = rememberTimePickerState(initialHour = chosen.hour, initialMinute = chosen.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { pickTime = false },
            title = { Text(draft.timeMode.label) },
            text = { TimePicker(state) },
            confirmButton = {
                TextButton(onClick = { setTime(clock = LocalTime(state.hour, state.minute)); pickTime = false }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickTime = false }) { Text("Cancel") } },
        )
    }
    if (confirmDelete) DeleteJourneyDialog(journey, onDismiss = { confirmDelete = false }, onDelete = {
        confirmDelete = false
        prefs.deleteJourney(journey.id)
        nav.closeJourney(journey.id)
    })
}

@Composable
private fun FieldTitle(text: String) =
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)

@Composable
private fun PointField(label: String, point: JourneyPoint?, onClick: () -> Unit) {
    val home by AppState.prefs.home.collectAsState()
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            when (point?.kind) {
                JourneyPoint.Kind.MY_LOCATION -> MyLocationIcon
                JourneyPoint.Kind.HOME -> Icons.Filled.Home
                else -> Icons.Filled.Place
            },
            contentDescription = null, tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                when (point?.kind) {
                    null -> "Choose…"
                    JourneyPoint.Kind.HOME -> home?.label?.substringBefore(",")?.let { if (it == "Home") it else "Home · $it" } ?: "Home (not set yet)"
                    else -> point.title
                },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (point == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

/** Choose a start or destination: an address, my location, a spot on the map, home or a saved destination. */
@Composable
private fun PointPickerDialog(title: String, onDismiss: () -> Unit, onMap: () -> Unit, onPick: (JourneyPoint) -> Unit) {
    val home by AppState.prefs.home.collectAsState()
    val places by AppState.prefs.places.collectAsState()
    var typing by remember { mutableStateOf(false) }

    @Composable
    fun Choice(icon: ImageVector, text: String, sub: String?, onClick: () -> Unit) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(text, style = MaterialTheme.typography.bodyLarge)
                if (!sub.isNullOrBlank()) {
                    Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                // Search first, so its matches stay clear of the keyboard; the shortcuts step aside while it's used.
                PlaceSearch("Search", onPick = { onPick(JourneyPoint(JourneyPoint.Kind.PLACE, it.label, it.lat, it.lon)) },
                    onTyping = { typing = it })
                if (!typing) {
                    Choice(MyLocationIcon, "My location", "Wherever you are when you plan it") { onPick(JourneyPoint.MY_LOCATION) }
                    Choice(MapIcon, "Pick on the map", "Move the map to put the pin on the spot", onMap)
                    home?.let { h -> Choice(Icons.Filled.Home, "Home", h.label.takeIf { it != "Home" }) { onPick(JourneyPoint.HOME) } }
                    places.forEach { p ->
                        Choice(Icons.Filled.Place, p.name, p.address) { onPick(JourneyPoint(JourneyPoint.Kind.PLACE, p.name, p.lat, p.lon)) }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A map with a pin fixed in the middle: move the map until the pin is on the spot, then "Use this spot". */
@Composable
private fun MapPointPicker(title: String, initial: JourneyPoint?, nav: Navigator, onBack: () -> Unit, onPick: (JourneyPoint) -> Unit) {
    val city by AppState.prefs.activeCity.collectAsState()
    val place = initial?.takeIf { it.kind == JourneyPoint.Kind.PLACE }
    var centre by remember { mutableStateOf<LatLon?>(null) }
    var address by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(centre) {
        address = null
        val c = centre ?: return@LaunchedEffect
        delay(400) // once the map stops moving
        address = describePlace(c)
    }

    Column(Modifier.fillMaxSize()) {
        TitleBar(title, onBack = onBack)
        Box(Modifier.fillMaxWidth().weight(1f)) {
            TransitMap(
                modifier = Modifier.fillMaxSize(),
                centre = place?.let { LatLon(it.lat, it.lon) } ?: LatLon(city.lat, city.lon),
                centreKey = 0,
                stops = emptyList(),
                vehicles = emptyList(),
                vehicleLook = null,
                pins = emptyList(),
                onStopClick = {},
                onVisibleBoxChanged = { centre = it.centre },
                startBox = if (place == null) nav.lastMapBox(city) else null,
            )
            // The pin's tip marks the middle of the map.
            Icon(Icons.Filled.Place, contentDescription = "Chosen spot", tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.Center).offset(y = (-18).dp).size(44.dp))
            Card(Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = 28.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(address ?: "Move the map to put the pin on the spot", style = MaterialTheme.typography.bodyLarge,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Button(enabled = centre != null, modifier = Modifier.fillMaxWidth(), onClick = {
                        centre?.let { onPick(JourneyPoint(JourneyPoint.Kind.PLACE, address ?: JourneyPoint.MAP_SPOT, it.lat, it.lon)) }
                    }) { Text("Use this spot") }
                }
            }
        }
    }
}

// ---- Results -----------------------------------------------------------------------------------------------

/** What planning a journey came to: the result, and the ends and time it was worked out for. */
private class Planned(val result: PlanResult, val from: LatLon? = null, val to: LatLon? = null, val time: Long? = null)

/** Plans a journey and shows the ways to make it. */
@Composable
fun JourneyScreen(opened: SavedJourney, nav: Navigator) {
    val prefs = AppState.prefs
    val city by prefs.activeCity.collectAsState()
    val fare by prefs.fareCategory.collectAsState()
    val home by prefs.home.collectAsState()
    val savedList by prefs.journeys.collectAsState()
    val saved = savedList.firstOrNull { it.id == opened.id }
    val journey = saved ?: opened
    val arriveBy = journey.timeMode == TimeMode.ARRIVE
    var refresh by remember { mutableIntStateOf(0) }
    var planned by remember { mutableStateOf<Planned?>(null) }

    // The name isn't part of the trip: changing it alone needn't plan again.
    LaunchedEffect(journey.copy(name = ""), refresh, fare, home, city) {
        planned = null
        suspend fun find(p: JourneyPoint?): LatLon? = when (p?.kind) {
            null -> null
            JourneyPoint.Kind.HOME -> home?.let { LatLon(it.lat, it.lon) }
            JourneyPoint.Kind.PLACE -> LatLon(p.lat, p.lon)
            JourneyPoint.Kind.MY_LOCATION -> startHere(city)
        }
        val ends = listOf(journey.from, journey.to)
        planned = if (home == null && JourneyPoint.HOME in ends) {
            Planned(PlanResult(emptyList(), message = "Home isn't set for ${city.label} yet. Set it on the Get home tab, or edit this journey."))
        } else {
            val (from, to) = ends.map { find(it) }
            val time = journey.effectiveTime()
            if (from == null || to == null) Planned(PlanResult(emptyList(), message = NO_LOCATION))
            else Planned(AppState.repo.plan(from, to, fare, time, arriveBy, journey.modes), from, to, time)
        }
    }
    val roller = rememberJourneyRoller(planned, planned?.result?.options.orEmpty(), leaveNow = planned?.time == null) { later, than ->
        val from = planned?.from
        val to = planned?.to
        if (from == null || to == null) emptyList() else AppState.repo.planMore(from, to, fare, journey.modes, later, than)
    }

    Column(Modifier.fillMaxSize()) {
        TitleBar(journey.title, onBack = nav::back) {
            IconButton(onClick = { refresh++ }) { Icon(Icons.Filled.Refresh, contentDescription = "Plan again") }
            IconButton(onClick = { nav.open(Screen.EditJourney(journey)) }) { Icon(Icons.Filled.Edit, contentDescription = "Edit journey") }
        }
        Column(Modifier.padding(horizontal = 16.dp)) {
            if (journey.name.isNotBlank()) Text("${journey.from.title} → ${journey.to?.title}", style = MaterialTheme.typography.bodyLarge)
            val transport = journey.modes.sortedBy { it.ordinal }.joinToString(", ") { city.planModeLabel(it) }
            FinePrint("${journey.whenText()} · ${if (transport.isEmpty()) "any transport" else "$transport only"} · ${city.fareLabel(fare)}")
            if (saved == null) {
                TextButton(onClick = { prefs.saveJourney(journey) }, contentPadding = PaddingValues(0.dp)) { Text("Save to Journeys") }
            }
        }
        Refreshable(onRefresh = { refresh++ }) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 6.dp, bottom = 24.dp)) {
                val toHome = journey.to?.kind == JourneyPoint.Kind.HOME
                val name = journey.to?.takeIf { it.kind == JourneyPoint.Kind.PLACE }?.title ?: "your location"
                journeyOptions(planned?.result, roller, planned?.from, planned?.to, name, toHome, city, nav, planned?.time, arriveBy)
            }
        }
    }
}
