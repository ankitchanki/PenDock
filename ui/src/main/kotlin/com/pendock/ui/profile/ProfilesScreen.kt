package com.pendock.ui.profile

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.pendock.core.action.ActionPlan
import com.pendock.core.action.CoordinateMapping
import com.pendock.core.action.MacroStep
import com.pendock.core.action.NodeSelector
import com.pendock.core.action.PenAction
import com.pendock.core.action.TargetMapping
import com.pendock.core.profile.AppMode
import com.pendock.core.profile.AppProfile
import com.pendock.core.profile.CaptureScope
import com.pendock.core.profile.MappingRequest
import com.pendock.core.profile.ProfileJson
import com.pendock.core.profile.TapBinding
import com.pendock.core.profile.TapGesture
import com.pendock.core.profile.TapKind
import com.pendock.ui.ProfileDestination
import java.util.Locale

private val colors = darkColorScheme(
    primary = Color(0xffb7dbca),
    onPrimary = Color(0xff14372a),
    background = Color(0xff141516),
    onBackground = Color(0xfff4f4f3),
    surface = Color(0xff1e2022),
    onSurface = Color(0xfff4f4f3),
    surfaceVariant = Color(0xff292c2e),
    onSurfaceVariant = Color(0xffc4c9c7),
    outline = Color(0xff838a86),
)

@Composable
internal fun ProfilesScreen(
    model: ProfilesViewModel,
    destination: ProfileDestination?,
    arming: Boolean,
    launchMapper: (MappingRequest) -> Unit,
    close: () -> Unit,
) {
    val file by model.files.collectAsState()
    val apps by model.apps.collectAsState()
    val preview by model.preview.collectAsState()
    val message by model.message.collectAsState()
    val importing by model.importing.collectAsState()
    var selectedPackage by rememberSaveable(destination) { mutableStateOf(destination?.packageName) }
    var selectedAction by rememberSaveable(destination) { mutableStateOf(destination?.action?.name) }
    var filter by rememberSaveable { mutableStateOf("") }
    var remove by rememberSaveable { mutableStateOf<String?>(null) }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(model::readImport)
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(model::export)
    }
    fun back() {
        when {
            selectedAction != null -> selectedAction = null
            selectedPackage != null -> selectedPackage = null
            else -> close()
        }
    }
    BackHandler(selectedPackage != null, ::back)

    MaterialTheme(colorScheme = colors) {
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                val packageName = selectedPackage
                val launchable = apps.firstOrNull { it.packageName == packageName }
                val title = launchable?.label ?: packageName ?: "App profiles"
                val saved = file
                val profile = if (packageName != null) saved?.profileFor(packageName) ?: AppProfile(packageName) else null
                val action = PenAction.entries.firstOrNull { it.name == selectedAction }
                Column(Modifier.widthIn(max = 720.dp).fillMaxSize().padding(horizontal = 20.dp)) {
                    TextButton(::back, contentPadding = PaddingValues(horizontal = 0.dp)) {
                        Text(if (packageName == null) "Back to PenDock" else if (action != null) "Back to app profile" else "All apps")
                    }
                    Text(if (action != null) action.label() else title, style = MaterialTheme.typography.headlineMedium)
                    if (packageName != null) Text(
                        if (action != null) title else packageName,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (saved == null) {
                        if (message == null) CircularProgressIndicator(Modifier.padding(top = 20.dp))
                    } else if (profile == null) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text("Show dock only in selected apps")
                                Text("Mark the apps where you want the dock and pen shortcuts.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(saved.selectedAppsOnly, model::setSelectedAppsOnly,
                                modifier = Modifier.semantics { contentDescription = "Show dock only in selected apps" })
                        }
                        Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ import.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) {
                                Text("Import JSON")
                            }
                            OutlinedButton({ export.launch("pendock-profiles.json") }) { Text("Export JSON") }
                        }
                        OutlinedTextField(
                            filter, { filter = it }, Modifier.fillMaxWidth(),
                            label = { Text("Find an app") }, singleLine = true,
                        )
                        val installed = remember(apps, saved, filter) {
                            val chosen = apps.associate { it.packageName to it.label }
                            val missing = saved.profiles.filter { it.packageName !in chosen }
                                .associate { it.packageName to it.packageName }
                            (chosen + missing).entries.filter { (name, label) ->
                                filter.isBlank() || name.contains(filter, true) || label.contains(filter, true)
                            }
                        }
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentPadding = PaddingValues(vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (installed.isEmpty()) item { Text("No matching apps.") }
                            items(installed, key = { it.key }) { (name, label) ->
                                val custom = saved.profileFor(name)
                                Surface(
                                    onClick = { selectedPackage = name },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MaterialTheme.shapes.medium,
                                    color = MaterialTheme.colorScheme.surface,
                                ) {
                                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(label, style = MaterialTheme.typography.titleMedium)
                                            Text(
                                                if (custom == null) name else "${custom.mode.label()} · ${custom.actions.size} configured actions",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        if (saved.selectedAppsOnly) {
                                            Switch(custom?.showDock == true, { enabled ->
                                                model.update(name) { it.copy(showDock = enabled) }
                                            }, modifier = Modifier.semantics { contentDescription = "Show dock in $label" })
                                        }
                                    }
                                }
                            }
                        }
                    } else if (action == null) {
                        ProfileEditor(
                            profile,
                            saved.profileFor(profile.packageName) != null,
                            { edit -> model.update(profile.packageName, edit) },
                            { selectedAction = it.name },
                            { remove = profile.packageName },
                        )
                    } else {
                        ActionEditor(
                            profile,
                            action,
                            launchable != null && !arming,
                            { plan -> model.update(profile.packageName) { it.withAction(action, plan(it.actions[action] ?: ActionPlan())) } },
                            launchMapper,
                        )
                    }
                }
            }

            preview?.let { incoming ->
                AlertDialog(
                    onDismissRequest = model::dismissPreview,
                    title = { Text("Import profiles") },
                    text = {
                        Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${incoming.profiles.size} apps · ${incoming.profiles.sumOf { it.actions.size }} configured actions")
                            incoming.profiles.forEach { Text(it.packageName) }
                            Text("Merge preserves other apps and replaces matching action plans. Replace uses only this file’s profiles.")
                        }
                    },
                    confirmButton = {
                        Column {
                            TextButton({ model.confirmImport(false) }, enabled = !importing) { Text("Merge profiles") }
                            TextButton({ model.confirmImport(true) }, enabled = !importing) { Text("Replace all profiles") }
                        }
                    },
                    dismissButton = { TextButton(model::dismissPreview, enabled = !importing) { Text("Cancel") } },
                )
            }
            remove?.let { name ->
                AlertDialog(
                    onDismissRequest = { remove = null },
                    title = { Text("Remove app profile?") },
                    text = { Text("PenDock will restore the default toolbar and gestures for this app.") },
                    confirmButton = {
                        TextButton({
                            model.remove(name)
                            remove = null
                            selectedPackage = null
                        }) { Text("Remove") }
                    },
                    dismissButton = { TextButton({ remove = null }) { Text("Cancel") } },
                )
            }
            message?.let { notice ->
                AlertDialog(
                    onDismissRequest = { model.notice(null) },
                    text = { Text(notice) },
                    confirmButton = { TextButton({ model.notice(null) }) { Text("OK") } },
                )
            }
        }
    }
}

@Composable
private fun ProfileEditor(
    profile: AppProfile,
    stored: Boolean,
    update: ((AppProfile) -> AppProfile) -> Unit,
    openAction: (PenAction) -> Unit,
    remove: () -> Unit,
) {
    val possible = remember(profile.mode, profile.actions.keys, profile.taps, profile.holdAction) {
        (profile.mode.actions() + listOf(PenAction.SCROLL_UP, PenAction.SCROLL_DOWN) +
            TapGesture.entries.mapNotNull { profile.binding(it).action } +
            listOfNotNull(profile.holdAction) + profile.actions.keys).distinct()
    }
    LazyColumn(
        contentPadding = PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("Show dock in this app")
                    Text("Applies in selected-apps mode.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(profile.showDock == true, { enabled -> update { it.copy(showDock = enabled) } },
                    modifier = Modifier.semantics { contentDescription = "Show dock in this app" })
            }
        }
        item {
            Text("Toolbar mode", style = MaterialTheme.typography.titleMedium)
            Choice(profile.mode, AppMode.entries, AppMode::label) { next -> update { it.copy(mode = next) } }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text("PenDock owns the stylus button")
                    Text("Consume the verified T2 key in this app.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(profile.ownsButton, { enabled -> update { it.copy(ownsButton = enabled) } })
            }
        }
        item {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Tap gestures", style = MaterialTheme.typography.titleMedium)
        }
        items(TapGesture.entries) { gesture ->
            Text(gesture.name.lowercase().replaceFirstChar { it.uppercase() } + " tap")
            Choice(profile.binding(gesture), bindings, TapBinding::label) { binding ->
                update { it.copy(taps = it.taps + (gesture to binding)) }
            }
        }
        item {
            Text("Hold and release")
            Choice(profile.holdAction, listOf(null) + PenAction.entries,
                { it?.label() ?: "Hide toolbar" }) { next -> update { it.copy(holdAction = next) } }
            Text("For the physical pen button, run the wizard and enable button ownership if the app also reacts.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Action mappings", style = MaterialTheme.typography.titleMedium)
        }
        items(possible) { action ->
            val plan = profile.actions[action]
            OutlinedButton({ openAction(action) }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(action.label(), Modifier.weight(1f))
                    Text(if (plan == null) "Configure" else plan.summary(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (stored) item { TextButton(remove) { Text("Remove profile") } }
    }
}

@Composable
private fun ActionEditor(
    profile: AppProfile,
    action: PenAction,
    canMap: Boolean,
    update: ((ActionPlan) -> ActionPlan) -> Unit,
    launchMapper: (MappingRequest) -> Unit,
) {
    val plan = profile.actions[action] ?: ActionPlan()
    var scopeName by rememberSaveable(profile.packageName, action.name) {
        val hasSizedCapture = plan.direct.coordinates.any { it.match.bucket != null }
        mutableStateOf((if (action.isHistory && !hasSizedCapture) CaptureScope.ORIENTATION else CaptureScope.WINDOW_SIZE).name)
    }
    val scope = CaptureScope.valueOf(scopeName)
    var selectorIndex by remember { mutableStateOf<Int?>(null) }
    fun launch(index: Int? = null) = launchMapper(MappingRequest(profile.packageName, action, scope, index))
    fun change(index: Int?, transform: (TargetMapping) -> TargetMapping) {
        update { current ->
            if (index == null) current.copy(direct = transform(current.direct)) else {
                val steps = current.macro.toMutableList()
                if (index in steps.indices) {
                    steps[index] = steps[index].copy(target = transform(steps[index].target))
                } else if (index == steps.size && steps.size < 8) {
                    val newTarget = transform(TargetMapping())
                    if (newTarget != TargetMapping()) steps.add(MacroStep(newTarget))
                }
                current.copy(macro = steps)
            }
        }
    }
    LazyColumn(
        contentPadding = PaddingValues(vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Apply captured points to")
            Choice(scope, CaptureScope.entries, CaptureScope::label) { scopeName = it.name }
        }
        item {
            Text("Direct mapping", style = MaterialTheme.typography.titleLarge)
            Text(plan.direct.summary(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (action.isHistory) Text("Capture the app’s own ${action.label()} button, then test and save the point.")
            Button(onClick = { launch() }, enabled = canMap) { Text("Open Mapper") }
            TextButton({ selectorIndex = -1 }) { Text("Edit direct selector") }
        }
        items(plan.direct.coordinates) { point ->
            CoordinateRow(point) { change(null) { it.copy(coordinates = it.coordinates.filterNot { stored -> stored.match == point.match }) } }
        }
        item {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text("Macro fallback", style = MaterialTheme.typography.titleLarge)
            Text("Steps run in order when the direct mapping can’t run.")
        }
        items(plan.macro.size) { index ->
            val step = plan.macro[index]
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Step ${index + 1}", style = MaterialTheme.typography.titleMedium)
                Text(step.target.summary(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton({ launch(index) }, enabled = canMap) { Text("Map step ${index + 1}") }
                TextButton({ selectorIndex = index }) { Text("Edit step selector") }
                step.target.coordinates.forEach { point ->
                    CoordinateRow(point) {
                        change(index) { it.copy(coordinates = it.coordinates.filterNot { stored -> stored.match == point.match }) }
                    }
                }
                DelayField(step.delayAfterMs) { delay ->
                    update { current ->
                        current.copy(macro = current.macro.mapIndexed { i, item ->
                            if (i == index) item.copy(delayAfterMs = delay) else item
                        })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton({ update { it.moveStep(index, -1) } }, enabled = index > 0) { Text("Move up") }
                    TextButton({ update { it.moveStep(index, 1) } }, enabled = index < plan.macro.lastIndex) { Text("Move down") }
                }
                TextButton({
                    update { current -> current.copy(macro = current.macro.filterIndexed { i, _ -> i != index }) }
                }) { Text("Remove step ${index + 1}") }
                HorizontalDivider()
            }
        }
        if (plan.macro.size < 8) item {
            OutlinedButton({ launch(plan.macro.size) }, enabled = canMap) { Text("Map a new step") }
            TextButton({ selectorIndex = plan.macro.size }) { Text("Add selector step") }
        }
    }
    selectorIndex?.let { editable ->
        val index = editable.takeUnless { it == -1 }
        val selector = if (index == null) plan.direct.node else plan.macro.getOrNull(index)?.target?.node
        SelectorDialog(selector, { selectorIndex = null }) { newSelector ->
            change(index) { it.copy(node = newSelector) }
            selectorIndex = null
        }
    }
}

@Composable
private fun CoordinateRow(point: CoordinateMapping, remove: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        val scope = if (point.match.orientation == null) "All windows" else {
            listOfNotNull(point.match.orientation?.name?.lowercase()?.replaceFirstChar { it.uppercase() },
                point.match.bucket?.name?.lowercase()).joinToString(" · ")
        }
        Text("$scope · ${point.target.anchor.name.lowercase().replace('_', ' ')}", Modifier.weight(1f))
        TextButton(remove) { Text("Remove") }
    }
}

@Composable
private fun DelayField(saved: Long, apply: (Long) -> Unit) {
    var value by rememberSaveable(saved) { mutableStateOf(saved.toString()) }
    val delay = value.toLongOrNull()?.takeIf { it in 0L..1000L }
    OutlinedTextField(value, { value = it }, label = { Text("Delay after step (ms)") }, singleLine = true,
        isError = delay == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    if (delay != saved) {
        TextButton({ delay?.let(apply) }, enabled = delay != null) { Text("Apply delay") }
    }
}

@Composable
private fun SelectorDialog(selector: NodeSelector?, dismiss: () -> Unit, save: (NodeSelector?) -> Unit) {
    var id by rememberSaveable { mutableStateOf(selector?.viewId.orEmpty()) }
    var names by rememberSaveable { mutableStateOf(selector?.descriptions?.joinToString("\n").orEmpty()) }
    var labels by rememberSaveable { mutableStateOf(selector?.labels?.joinToString("\n").orEmpty()) }
    val descriptions = names.lines().map(String::trim).filter(String::isNotEmpty)
    val texts = labels.lines().map(String::trim).filter(String::isNotEmpty)
    val resourceId = id.trim().ifEmpty { null }
    val idValid = resourceId == null || ProfileJson.isViewId(resourceId)
    val labelsValid = listOf(descriptions, texts).all { group ->
        group.size <= 16 && group.all { it.length <= 100 && it.none(Char::isISOControl) }
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Edit control selector") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(id, { id = it }, label = { Text("Resource ID") },
                    placeholder = { Text("com.example.app:id/undo") }, singleLine = true, isError = !idValid)
                OutlinedTextField(names, { names = it }, label = { Text("Content descriptions") }, supportingText = { Text("One label per line") })
                OutlinedTextField(labels, { labels = it }, label = { Text("Visible labels") }, supportingText = { Text("One label per line") })
                if (!labelsValid) Text("Enter up to 16 labels per field, with at most 100 characters each.")
            }
        },
        confirmButton = {
            TextButton({
                val result = NodeSelector(resourceId, descriptions, texts)
                save(result.takeUnless { it == NodeSelector() })
            }, enabled = idValid && labelsValid) { Text("Save selector") }
        },
        dismissButton = { TextButton(dismiss) { Text("Cancel") } },
    )
}

@Composable
private fun <T> Choice(current: T, options: List<T>, label: (T) -> String, select: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ expanded = true }) { Text(label(current)) }
        DropdownMenu(expanded, { expanded = false }) {
            for (option in options) {
                DropdownMenuItem(text = { Text(label(option)) }, onClick = {
                    expanded = false
                    select(option)
                })
            }
        }
    }
}

private val bindings = listOf(TapBinding(TapKind.TOOLBAR), TapBinding(TapKind.DISABLED)) +
    PenAction.entries.map { TapBinding(TapKind.ACTION, it) }

private fun TapBinding.label() = when (kind) {
    TapKind.TOOLBAR -> "Toggle toolbar"
    TapKind.DISABLED -> "Do nothing"
    TapKind.ACTION -> requireNotNull(action).label()
}

private fun PenAction.label() = when (this) {
    PenAction.PLAY_PAUSE -> "Play or pause"
    PenAction.NEW_TAB -> "New tab"
    PenAction.SCROLL_DOWN -> "Scroll down"
    PenAction.SCROLL_UP -> "Scroll up"
    PenAction.SEEK_FORWARD -> "Seek forward 10 seconds"
    PenAction.SEEK_BACKWARD -> "Seek backward 10 seconds"
    PenAction.PEN_BLACK -> "Black ink"
    PenAction.PEN_BLUE -> "Blue ink"
    PenAction.PEN_RED -> "Red ink"
    PenAction.PEN_WIDTH_2PT -> "2 point pen width"
    PenAction.PEN_WIDTH_5PT -> "5 point pen width"
    else -> name.lowercase(Locale.ROOT).replaceFirstChar { it.uppercase() }
}

private fun AppMode.label(): String = when (this) {
    AppMode.NOTES -> "Notes"
    AppMode.BROWSER -> "Browser"
    AppMode.READING_MEDIA -> "Reading and media"
    AppMode.IDLE -> "General"
}

private fun AppMode.actions(): List<PenAction> = when (this) {
    AppMode.NOTES -> listOf(PenAction.UNDO, PenAction.REDO, PenAction.PEN, PenAction.PEN_BLACK,
        PenAction.PEN_BLUE, PenAction.PEN_RED, PenAction.PEN_WIDTH_2PT, PenAction.PEN_WIDTH_5PT,
        PenAction.HIGHLIGHTER, PenAction.LASSO)
    AppMode.BROWSER -> listOf(PenAction.BACK, PenAction.FORWARD, PenAction.RELOAD, PenAction.NEW_TAB, PenAction.SCROLL_DOWN)
    AppMode.READING_MEDIA -> listOf(PenAction.HIGHLIGHT, PenAction.SCREENSHOT, PenAction.PLAY_PAUSE,
        PenAction.SEEK_FORWARD, PenAction.SEEK_BACKWARD)
    AppMode.IDLE -> PenAction.entries
}

private fun CaptureScope.label() = when (this) {
    CaptureScope.WINDOW_SIZE -> "Current orientation and width"
    CaptureScope.ORIENTATION -> "Current orientation, any width"
    CaptureScope.ALL_WINDOWS -> "All windows"
}

private fun ActionPlan.moveStep(index: Int, delta: Int): ActionPlan {
    val next = index + delta
    if (index !in macro.indices || next !in macro.indices) return this
    return copy(macro = macro.toMutableList().apply { add(next, removeAt(index)) })
}

private fun ActionPlan.summary() = if (macro.isEmpty()) direct.summary() else {
    if (direct == TargetMapping()) "${macro.size} macro steps" else "Mapped · ${macro.size} steps"
}

private fun TargetMapping.summary(): String = when {
    coordinates.isNotEmpty() -> "${coordinates.size} window variants"
    node != null -> "Selector saved"
    else -> "No mapping yet"
}
