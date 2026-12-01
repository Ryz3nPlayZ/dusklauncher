@file:OptIn(ExperimentalOneConfigUiApi::class)

package org.polyfrost.polyplus.client.gui.screens.dusk

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import kotlinx.coroutines.withContext
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.Card
import org.polyfrost.oneconfig.api.ui.v1.components.ChipDefaults
import org.polyfrost.oneconfig.api.ui.v1.components.ControlSize
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.EmptyState
import org.polyfrost.oneconfig.api.ui.v1.components.LoadState
import org.polyfrost.oneconfig.api.ui.v1.components.ScrollContainer
import org.polyfrost.oneconfig.api.ui.v1.components.SelectionDefaults
import org.polyfrost.oneconfig.api.ui.v1.components.TabItem
import org.polyfrost.oneconfig.api.ui.v1.components.TabRow
import org.polyfrost.oneconfig.api.ui.v1.components.TabStyle
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.components.TextField
import org.polyfrost.oneconfig.api.ui.v1.components.selectableRow
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.polyplus.client.dusk.DuskMenu
import org.polyfrost.polyplus.client.gui.SOCIAL_ASSETS
import org.polyfrost.polyplus.client.gui.ThemedIcon

private const val ICON_MAX = 128
private val MinTile = 120.dp
private val Gap = 8.dp
private val HEX = Regex("#?[0-9a-fA-F]{6}")

// the category the page last showed, kept while the game runs
private var lastCategory = "crystal"

/** Dusk's Styles page in the Dusk+ window: per-item resource-pack picks, recolours and saved setups. */
@Composable
internal fun DuskStylesPage(header: @Composable () -> Unit) {
    val theme = OneConfigTheme.current
    var tab by remember { mutableStateOf("STYLES") }
    var reload by remember { mutableIntStateOf(0) }
    var loaded by remember { mutableStateOf(false) }
    var changes by remember { mutableIntStateOf(0) }
    var category by remember { mutableStateOf(lastCategory) }
    val changed: () -> Unit = { changes++ }

    // the game reloads its resources once, when the page closes, and only if a pick changed
    DisposableEffect(Unit) {
        DuskMenu.stylesOpened()
        onDispose { DuskMenu.stylesClosed() }
    }
    LaunchedEffect(reload) {
        withContext(Dispatchers.IO) { DuskMenu.scanStyles() }
        loaded = true
        changed()
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        header()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TabRow(
                listOf(TabItem("STYLES", "Styles"), TabItem("SETUPS", "Setups")),
                tab,
                { tab = it },
                style = TabStyle.Chips,
                size = ChipDefaults.size,
                fill = false,
            )
            val status = remember(category, changes) { if (tab == "STYLES") DuskMenu.styleStatus(category) else "" }
            Text(status, Modifier.weight(1f), color = theme.mutedText, style = theme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton("Open folder", { DuskMenu.openStylesFolder() }, style = ControlStyle.Secondary)
            TextButton("Refresh", { loaded = false; reload++ }, style = ControlStyle.Secondary)
        }
        when {
            !DuskMenu.present -> EmptyState("Dusk Client isn't loaded", Modifier.fillMaxSize())
            !loaded -> EmptyState("Reading the styles folder", Modifier.fillMaxSize(), state = LoadState.Loading)
            tab == "SETUPS" -> Setups(changes, changed)
            else -> Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val cats = remember(changes) { DuskMenu.styleCategories() }
                if (cats.none { it.id == category }) cats.firstOrNull()?.let { category = it.id }
                ScrollContainer(rememberScrollState(), Modifier.width(170.dp).fillMaxSize(), fadingEdges = true) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        cats.forEach { c ->
                            CategoryRow(c, c.id == category) { category = c.id; lastCategory = c.id }
                        }
                    }
                }
                ScrollContainer(rememberScrollState(), Modifier.weight(1f).fillMaxSize(), fadingEdges = true) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Looks(category, changes, changed)
                        Packs(category, changes, changed)
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberIcon(key: String, load: () -> ByteArray?): ImageBitmap? =
    produceState<ImageBitmap?>(null, key) {
        value = withContext(Dispatchers.IO) { load()?.let { decode(it, ICON_MAX, firstFrame = true) } }
    }.value

@Composable
private fun CategoryRow(c: DuskMenu.StyleCategory, selected: Boolean, onClick: () -> Unit) {
    val theme = OneConfigTheme.current
    val icon = rememberIcon("cat:${c.id}") { DuskMenu.styleCategoryIcon(c.id) }
    Row(
        Modifier.fillMaxWidth().height(34.dp).selectableRow(selected, onClick, c.name, shape = RoundedCornerShape(6.dp)).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
            // vanilla textures are 16px pixel art, so they stay sharp
            if (icon != null) Image(icon, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, filterQuality = FilterQuality.None)
            // model-only items (shield) have no flat texture
            else ThemedIcon(SOCIAL_ASSETS + "package-01.svg", theme.mutedText, 16.dp)
        }
        Text(c.name, Modifier.weight(1f), color = SelectionDefaults.itemContentColor(selected), style = theme.typography.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (c.set) Box(Modifier.size(6.dp).clip(CircleShape).background(theme.success))
    }
}

@Composable
private fun Looks(category: String, changes: Int, changed: () -> Unit) {
    val theme = OneConfigTheme.current
    val looks = remember { DuskMenu.styleLooks() }
    val current = remember(category, changes) { DuskMenu.styleLook(category) }
    val seeThrough = remember(category, changes) { DuskMenu.styleSeeThrough(category) }
    var custom by remember(category) { mutableStateOf(current.takeIf { it.startsWith("#") }) }
    Card(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Look", Modifier.width(44.dp), color = theme.mutedText, style = theme.typography.small)
                looks.forEach { (id, name, swatch) ->
                    Swatch(if (id.isEmpty()) theme.mutedText.copy(alpha = 0.25f) else Color(swatch), current == id, name) {
                        DuskMenu.setStyleLook(category, id); custom = null; changed()
                    }
                }
                val hex = current.takeIf { it.startsWith("#") }
                Swatch(hex?.let { Color(0xFF000000 or it.drop(1).toLong(16)) } ?: theme.mutedText.copy(alpha = 0.1f), hex != null, "Custom colour") {
                    custom = hex ?: "#"
                }
                Spacer(Modifier.weight(1f))
                if (seeThrough != null) {
                    TextButton("See-through: $seeThrough", { DuskMenu.cycleStyleSeeThrough(); changed() }, style = ControlStyle.Secondary, size = ControlSize.Compact)
                }
            }
            custom?.let { draft ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Spacer(Modifier.width(44.dp))
                    val commit = {
                        if (HEX.matches(draft)) {
                            DuskMenu.setStyleLook(category, "#" + draft.removePrefix("#"))
                            changed()
                        }
                    }
                    // shortcut: a hex field, not a colour picker; add a picker if people ask
                    TextField(draft, { custom = it.take(7) }, Modifier.width(120.dp), placeholder = "#RRGGBB", size = ControlSize.Compact, maxLength = 7, onSubmit = commit)
                    TextButton("Use", commit, style = ControlStyle.Primary, size = ControlSize.Compact, enabled = HEX.matches(draft))
                }
            }
        }
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, label: String, onClick: () -> Unit) {
    val theme = OneConfigTheme.current
    val shape = RoundedCornerShape(5.dp)
    Box(
        Modifier.size(22.dp)
            .border(if (selected) 2.dp else 1.dp, if (selected) theme.textColor else theme.mutedText.copy(alpha = 0.3f), shape)
            .padding(3.dp)
            .clip(shape)
            .background(color)
            .selectableRow(selected, onClick, label, shape = shape),
    )
}

@Composable
private fun Packs(category: String, changes: Int, changed: () -> Unit) {
    val theme = OneConfigTheme.current
    val all = remember(category, changes) { DuskMenu.styles(category) }
    val (addons, main) = all.partition { it.addon }
    if (all.size <= 1) {
        Text(
            "No packs in the styles folder yet. Put resource packs (zips or folders) there with Open folder, then press Refresh.",
            Modifier.padding(4.dp), color = theme.mutedText, style = theme.typography.body,
        )
    }
    val pick = { s: DuskMenu.Style -> DuskMenu.pickStyle(category, s.file); changed() }
    TileGrid(main, pick)
    if (addons.isNotEmpty()) {
        Text("Add-ons stack with the pick above", Modifier.padding(top = 4.dp), color = theme.mutedText, style = theme.typography.small)
        TileGrid(addons, pick)
    }
}

@Composable
private fun TileGrid(items: List<DuskMenu.Style>, onPick: (DuskMenu.Style) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cols = ((maxWidth + Gap) / (MinTile + Gap)).toInt().coerceAtLeast(1)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Gap)) {
            items.chunked(cols).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                    row.forEach { s -> StyleTile(s, Modifier.weight(1f)) { onPick(s) } }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun StyleTile(s: DuskMenu.Style, modifier: Modifier, onClick: () -> Unit) {
    val theme = OneConfigTheme.current
    val shape = RoundedCornerShape(8.dp)
    val icon = if (s.file.isEmpty()) null else rememberIcon("style:${s.file}") { DuskMenu.styleIcon(s.file) }
    Column(
        modifier
            .border(if (s.picked) 2.dp else 1.dp, if (s.picked) theme.success else theme.mutedText.copy(alpha = 0.2f), shape)
            .selectableRow(s.picked, onClick, s.name, shape = shape)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(6.dp)).background(theme.mutedText.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
            if (icon != null) {
                Image(icon, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, filterQuality = FilterQuality.None)
            } else {
                ThemedIcon(SOCIAL_ASSETS + if (s.file.isEmpty()) "x-close.svg" else "package-01.svg", theme.mutedText, 24.dp)
            }
            if (s.picked) {
                Box(Modifier.align(Alignment.TopEnd).padding(5.dp)) { ThemedIcon(SOCIAL_ASSETS + "check-circle.svg", theme.success, 18.dp) }
            }
        }
        Text(s.name, color = SelectionDefaults.itemContentColor(s.picked), style = theme.typography.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Setups(changes: Int, changed: () -> Unit) {
    val theme = OneConfigTheme.current
    val setups = remember(changes) { DuskMenu.styleSetups() }
    var note by remember { mutableStateOf<String?>(null) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton("Save current setup", {
                note = DuskMenu.saveStyleSetup()?.let { "Saved as $it" }
                changed()
            }, style = ControlStyle.Primary)
            note?.let { Text(it, color = theme.mutedText, style = theme.typography.small) }
        }
        if (setups.isEmpty()) {
            Text("No saved setups yet. A setup remembers every pick and look, so you can switch between them.", Modifier.padding(4.dp), color = theme.mutedText, style = theme.typography.body)
        }
        ScrollContainer(rememberScrollState(), Modifier.fillMaxWidth().weight(1f, fill = false), fadingEdges = true) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                setups.forEach { name ->
                    var sure by remember(name) { mutableStateOf(false) }
                    Card(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(name, Modifier.weight(1f), style = theme.typography.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            TextButton("Use", { DuskMenu.useStyleSetup(name); note = "Using $name"; changed() }, style = ControlStyle.Secondary, size = ControlSize.Compact)
                            TextButton(if (sure) "Sure?" else "Delete", {
                                if (sure) { DuskMenu.deleteStyleSetup(name); changed() } else sure = true
                            }, style = ControlStyle.Danger, size = ControlSize.Compact)
                        }
                    }
                }
            }
        }
    }
}
