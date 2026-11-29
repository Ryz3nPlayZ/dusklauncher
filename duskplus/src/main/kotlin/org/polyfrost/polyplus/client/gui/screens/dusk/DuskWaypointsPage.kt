@file:OptIn(ExperimentalOneConfigUiApi::class)

package org.polyfrost.polyplus.client.gui.screens.dusk

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.Card
import org.polyfrost.oneconfig.api.ui.v1.components.ChipDefaults
import org.polyfrost.oneconfig.api.ui.v1.components.ControlSize
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.EmptyState
import org.polyfrost.oneconfig.api.ui.v1.components.ScrollContainer
import org.polyfrost.oneconfig.api.ui.v1.components.SearchField
import org.polyfrost.oneconfig.api.ui.v1.components.TabItem
import org.polyfrost.oneconfig.api.ui.v1.components.TabRow
import org.polyfrost.oneconfig.api.ui.v1.components.TabStyle
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.components.TextField
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.polyplus.client.dusk.DuskMenu
import org.polyfrost.polyplus.client.gui.screens.settings.rememberRefresh

private const val MAX_QUERY = 32
private const val MAX_NAME = 32

/** Dusk's Waypoints page in the Dusk+ window: this world's waypoints, and importing another world's. */
@Composable
internal fun DuskWaypointsPage(header: @Composable () -> Unit) {
    var tab by remember { mutableStateOf("WAYPOINTS") }
    var query by remember { mutableStateOf("") }
    // bumped after each change; rememberRefresh keeps the distances current while the player moves
    var changes by remember { mutableIntStateOf(0) }
    val tick = rememberRefresh()
    var editing by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var draft by remember { mutableStateOf("") }
    val changed = { changes++ }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        header()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TabRow(
                listOf(TabItem("WAYPOINTS", "Waypoints"), TabItem("IMPORT", "Import")),
                tab,
                { tab = it; editing = null },
                style = TabStyle.Chips,
                size = ChipDefaults.size,
                fill = false,
            )
            SearchField(query, { query = it.take(MAX_QUERY) }, Modifier.weight(1f), placeholder = "Search", size = ControlSize.Regular)
            if (tab == "WAYPOINTS" && DuskMenu.canAddWaypoint()) {
                TextButton("Add here", {
                    val i = DuskMenu.addWaypoint()
                    if (i >= 0) {
                        query = ""
                        editing = i to "name"
                        draft = DuskMenu.waypoints().getOrNull(i)?.name.orEmpty()
                    }
                    changed()
                }, style = ControlStyle.Primary)
            }
        }
        if (!DuskMenu.present) {
            EmptyState("Dusk Client isn't loaded", Modifier.fillMaxSize())
            return@Column
        }
        val q = query.trim().lowercase()
        ScrollContainer(rememberScrollState(), Modifier.fillMaxWidth().weight(1f), fadingEdges = true) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (tab == "WAYPOINTS") {
                    val all = remember(changes, tick) { DuskMenu.waypoints() }
                    val shown = all.withIndex().filter { q.isEmpty() || it.value.name.lowercase().contains(q) }
                    when {
                        shown.isEmpty() && q.isNotEmpty() -> Message("No waypoint matches \"$query\".")
                        shown.isEmpty() && !DuskMenu.canImportWaypoints() -> Message("Join a world to see its waypoints.")
                        shown.isEmpty() -> Message("No waypoints in this world yet. Press Add here, or the Add Waypoint key in game.")
                    }
                    shown.forEach { (i, w) ->
                        WaypointRow(
                            w,
                            editing = editing?.takeIf { it.first == i }?.second,
                            draft = draft,
                            onDraft = { draft = it },
                            onEdit = { field -> editing = i to field; draft = if (field == "name") w.name else w.info.substringBefore("  ·").replace(",", "") },
                            onCommit = {
                                if (editing?.second == "name") DuskMenu.renameWaypoint(i, draft) else DuskMenu.moveWaypoint(i, draft)
                                editing = null
                                changed()
                            },
                            onColor = { DuskMenu.recolorWaypoint(i, 1); changed() },
                            onToggle = { DuskMenu.toggleWaypoint(i); changed() },
                            onDelete = { DuskMenu.deleteWaypoint(i); editing = null; changed() },
                        )
                    }
                } else {
                    val worlds = remember(changes) { DuskMenu.waypointWorlds() }
                    val shown = worlds.filter { q.isEmpty() || it.name.lowercase().contains(q) }
                    if (shown.isEmpty()) Message(if (q.isEmpty()) "No other world or server has waypoints to import." else "No world matches \"$query\".")
                    shown.forEach { ImportRow(it, onImport = { DuskMenu.importWaypoints(it.key).also { changed() } }) }
                }
            }
        }
    }
}

@Composable
private fun Message(text: String) {
    val theme = OneConfigTheme.current
    Text(text, Modifier.padding(4.dp), color = theme.mutedText, style = theme.typography.body)
}

@Composable
private fun WaypointRow(
    w: DuskMenu.Waypoint,
    editing: String?,
    draft: String,
    onDraft: (String) -> Unit,
    onEdit: (String) -> Unit,
    onCommit: () -> Unit,
    onColor: () -> Unit,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val theme = OneConfigTheme.current
    var sure by remember(w.name) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)).background(Color(w.color)).clickable(onClick = onColor))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (editing == "name") {
                    TextField(draft, onDraft, Modifier.fillMaxWidth(), placeholder = "Name", size = ControlSize.Compact, maxLength = MAX_NAME, onSubmit = onCommit)
                } else {
                    Text(w.name, Modifier.clickable { onEdit("name") }, color = if (w.shown) theme.textColor else theme.mutedText, style = theme.typography.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (editing == "coords") {
                    TextField(draft, onDraft, Modifier.fillMaxWidth(), placeholder = "x y z", size = ControlSize.Compact, onSubmit = onCommit)
                } else {
                    Text(w.info, Modifier.clickable { onEdit("coords") }, color = theme.mutedText, style = theme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (editing != null) TextButton("Save", onCommit, style = ControlStyle.Primary, size = ControlSize.Compact)
            TextButton(if (w.shown) "Shown" else "Hidden", onToggle, style = if (w.shown) ControlStyle.Secondary else ControlStyle.Ghost, size = ControlSize.Compact)
            TextButton(if (sure) "Sure?" else "Delete", { if (sure) onDelete() else sure = true }, style = ControlStyle.Danger, size = ControlSize.Compact)
        }
    }
}

@Composable
private fun ImportRow(world: DuskMenu.WaypointWorld, onImport: () -> Int) {
    val theme = OneConfigTheme.current
    var imported by remember(world.key) { mutableStateOf<Int?>(null) }
    Card(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(world.name, style = theme.typography.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val note = imported?.let { "  ·  imported $it" }.orEmpty()
                Text("${world.count} ${if (world.count == 1) "waypoint" else "waypoints"}$note", color = theme.mutedText, style = theme.typography.small)
            }
            if (DuskMenu.canImportWaypoints()) {
                TextButton("Import", { imported = onImport() }, style = ControlStyle.Secondary, size = ControlSize.Compact)
            }
        }
    }
}
