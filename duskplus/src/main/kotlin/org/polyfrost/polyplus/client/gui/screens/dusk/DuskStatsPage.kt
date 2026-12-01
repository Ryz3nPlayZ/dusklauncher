@file:OptIn(ExperimentalOneConfigUiApi::class)

package org.polyfrost.polyplus.client.gui.screens.dusk

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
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
import org.polyfrost.oneconfig.api.ui.v1.components.TooltipBox
import org.polyfrost.oneconfig.api.ui.v1.components.TooltipPlacement
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.polyplus.client.dusk.DuskMenu

private val ITEM_STATS = listOf("Mined", "Crafted", "Used", "Broken", "Picked up", "Dropped")
private val MOB_STATS = listOf("Killed", "Killed you")
private val MOB_KINDS = listOf("Hostile", "Animals", "Water", "Ambient", "Other")
private val GROUPS = listOf("Off", "Mod", "Type")
private val Deaths = Color(0xFFFF6B5E)
private const val REFRESH_MS = 2000L

// the page's choices last while the game runs, like the old screen's
private var lastTab by mutableIntStateOf(0)
private var az by mutableStateOf(false)
private var showEmpty by mutableStateOf(false)
private var group by mutableIntStateOf(0)
private val stat = intArrayOf(-1, -1, -1)

/** Dusk's Stats page in the Dusk+ window: general stats, items and mobs, read from the game's stat counter. */
@Composable
internal fun DuskStatsPage(header: @Composable () -> Unit) {
    val theme = OneConfigTheme.current
    var tab by remember { mutableIntStateOf(lastTab) }
    var query by remember { mutableStateOf("") }
    var shown by remember { mutableIntStateOf(stat[tab]) }
    var tick by remember { mutableIntStateOf(0) }
    val fresh = remember { mutableSetOf<Int>() }
    LaunchedEffect(Unit) {
        while (true) { delay(REFRESH_MS); tick++ }
    }
    // the first read of each tab rebuilds its rows, later reads only refresh the numbers
    val rows = remember(tab, tick) { DuskMenu.stats(tab, fresh.add(tab)) }
    val names = if (tab == 2) MOB_STATS else ITEM_STATS
    val key: (DuskMenu.Stat) -> Long = { s -> if (tab != 0 && shown >= 0) s.values.getOrElse(shown) { 0 }.toLong() else s.total }
    val list = remember(rows, query, shown, az, showEmpty, group) {
        val q = query.trim().lowercase()
        rows.filter { (q.isEmpty() || it.name.lowercase().contains(q) || it.id.contains(q)) && (showEmpty || tab == 0 || key(it) > 0) }
            .sortedWith(if (az) compareBy { it.name } else compareByDescending<DuskMenu.Stat>(key).thenBy { it.name })
            .let { sorted -> if (tab == 0 || group == 0) listOf("" to sorted) else grouped(sorted, tab) }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        header()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TabRow(
                listOf(TabItem("0", "General"), TabItem("1", "Items"), TabItem("2", "Mobs")),
                tab.toString(),
                { tab = it.toInt(); lastTab = tab; shown = stat[tab] },
                style = TabStyle.Chips,
                size = ChipDefaults.size,
                fill = false,
            )
            SearchField(query, { query = it.take(40) }, Modifier.weight(1f), placeholder = "Search", size = ControlSize.Regular)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Option(if (az) "Sort: A–Z" else "Sort: Most", az) { az = !az }
            if (tab != 0) {
                Option("Show: " + (names.getOrNull(shown) ?: "All"), shown >= 0) {
                    shown = if (shown + 1 >= names.size) -1 else shown + 1
                    stat[tab] = shown
                }
                Option("Group: " + GROUPS[group], group != 0) { group = (group + 1) % GROUPS.size }
                Option(if (showEmpty) "Empty: Shown" else "Empty: Hidden", showEmpty) { showEmpty = !showEmpty }
            }
            val count = list.sumOf { it.second.size }
            Text("$count " + listOf("stats", "items", "mobs")[tab], Modifier.weight(1f), color = theme.mutedText, style = theme.typography.small, maxLines = 1)
        }
        val empty = when {
            !DuskMenu.present -> "Dusk Client isn't loaded"
            rows.isEmpty() -> "Join a world to see statistics."
            list.all { it.second.isEmpty() } && query.isNotBlank() -> "Nothing matches \"${query.trim()}\"."
            list.all { it.second.isEmpty() } && tab == 0 -> "No statistics yet."
            list.all { it.second.isEmpty() } -> "Nothing here yet. Empty: Shown lists everything."
            else -> null
        }
        if (empty != null) EmptyState(empty, Modifier.fillMaxSize())
        else StatGrid(tab, list, if (tab != 0 && shown >= 0) shown else -1, names)
    }
}

@Composable
private fun Option(text: String, changed: Boolean, onClick: () -> Unit) =
    TextButton(text, onClick, style = if (changed) ControlStyle.Primary else ControlStyle.Secondary, size = ControlSize.Compact)

private fun grouped(sorted: List<DuskMenu.Stat>, tab: Int): List<Pair<String, List<DuskMenu.Stat>>> {
    val by: (DuskMenu.Stat) -> String = if (group == 1) { s -> s.mod } else { s -> if (tab == 2) s.kind else if (s.block) "Blocks" else "Items" }
    val rank: (String) -> Int = { g ->
        when {
            g == "Other" -> Int.MAX_VALUE
            group == 1 -> if (g == "Minecraft") -1 else 0
            tab == 2 -> MOB_KINDS.indexOf(g).let { if (it < 0) MOB_KINDS.size else it }
            else -> 0
        }
    }
    return sorted.groupBy(by).toList().sortedWith(compareBy<Pair<String, List<DuskMenu.Stat>>> { rank(it.first) }.thenBy { it.first })
}

@Composable
private fun StatGrid(tab: Int, list: List<Pair<String, List<DuskMenu.Stat>>>, shown: Int, names: List<String>) {
    val theme = OneConfigTheme.current
    val grid = rememberLazyGridState()
    val cells = when (tab) { 0 -> GridCells.Fixed(1); 1 -> GridCells.Adaptive(56.dp); else -> GridCells.Adaptive(116.dp) }
    ScrollContainer(grid, Modifier.fillMaxSize(), scrollbar = false) {
        LazyVerticalGrid(
            columns = cells,
            state = grid,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(if (tab == 0) 0.dp else 6.dp),
        ) {
            list.forEach { (name, stats) ->
                if (name.isNotEmpty()) item(key = "g:$name", span = { GridItemSpan(maxLineSpan) }) {
                    Text("$name · ${stats.size}", Modifier.padding(top = 6.dp), color = theme.mutedText, style = theme.typography.small)
                }
                when (tab) {
                    0 -> items(stats, key = { it.id }) { s -> GeneralRow(s, stats.indexOf(s) % 2 == 0) }
                    1 -> items(stats, key = { it.id }) { s -> ItemTile(s, shown, names) }
                    else -> items(stats, key = { it.id }) { s -> MobTile(s, names) }
                }
            }
        }
    }
}

@Composable
private fun GeneralRow(s: DuskMenu.Stat, even: Boolean) {
    val theme = OneConfigTheme.current
    Row(
        Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(4.dp))
            .background(if (even) theme.textColor.copy(alpha = 0.04f) else Color.Transparent).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(s.name, Modifier.weight(1f), color = theme.textColor, style = theme.typography.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(s.shown, color = OneConfigTheme.accent, style = theme.typography.body, maxLines = 1)
    }
}

@Composable
private fun rememberStatIcon(icon: String): ImageBitmap? =
    produceState<ImageBitmap?>(null, icon) {
        if (icon.isNotEmpty()) value = withContext(Dispatchers.IO) { DuskMenu.statIcon(icon)?.let { decode(it, 64, firstFrame = true) } }
    }.value

private fun tooltip(s: DuskMenu.Stat, names: List<String>): String = buildList {
    add(s.name)
    s.values.forEachIndexed { i, v -> if (v != 0 && !(names === ITEM_STATS && i == 0 && !s.block)) add("${names.getOrElse(i) { "?" }}: $v") }
    if (size == 1) add("Nothing yet")
    add(if (s.mod == "Minecraft") s.id else "${s.id} (${s.mod})")
}.joinToString("\n")

@Composable
private fun Picture(s: DuskMenu.Stat, size: Int) {
    val icon = rememberStatIcon(s.icon)
    Box(Modifier.size(size.dp), contentAlignment = Alignment.Center) {
        // item textures are 16px pixel art, so they stay sharp
        if (icon != null) Image(icon, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, filterQuality = FilterQuality.None)
    }
}

@Composable
private fun ItemTile(s: DuskMenu.Stat, shown: Int, names: List<String>) {
    val theme = OneConfigTheme.current
    TooltipBox(tooltip(s, names), Modifier, TooltipPlacement.AboveStart) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)).background(theme.textColor.copy(alpha = 0.05f)), contentAlignment = Alignment.Center) {
            Picture(s, 32)
            val n = if (shown >= 0) s.values.getOrElse(shown) { 0 }.toLong() else s.total
            if (n > 0) Text(compact(n), Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 2.dp), color = theme.textColor, style = theme.typography.small, maxLines = 1)
        }
    }
}

@Composable
private fun MobTile(s: DuskMenu.Stat, names: List<String>) {
    val theme = OneConfigTheme.current
    TooltipBox(tooltip(s, names), Modifier, TooltipPlacement.AboveStart) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(theme.textColor.copy(alpha = 0.05f)).padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Picture(s, 32)
            Text(s.name, color = theme.textColor, style = theme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(compact(s.values.getOrElse(0) { 0 }.toLong()), color = theme.textColor, style = theme.typography.small)
                Text("/", color = theme.mutedText, style = theme.typography.small)
                Text(compact(s.values.getOrElse(1) { 0 }.toLong()), color = Deaths, style = theme.typography.small)
            }
        }
    }
}

private fun compact(n: Long): String = when {
    n < 1_000 -> n.toString()
    n < 10_000 -> "%.1fk".format(n / 1_000.0)
    n < 1_000_000 -> "${n / 1_000}k"
    else -> "%.1fM".format(n / 1_000_000.0)
}
