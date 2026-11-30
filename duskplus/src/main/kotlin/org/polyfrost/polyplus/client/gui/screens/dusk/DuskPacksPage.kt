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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.polyplus.client.dusk.DuskMenu
import org.polyfrost.polyplus.client.gui.SOCIAL_ASSETS
import org.polyfrost.polyplus.client.gui.ThemedIcon
import org.polyfrost.polyplus.client.gui.lobbyshell.PageTitle
import org.polyfrost.polyplus.client.gui.rememberRemoteImage

private const val SEARCH_DEBOUNCE = 350L
private const val MAX_PACK_QUERY = 64
private val IconSize = 44.dp

private sealed interface Install {
    data object Running : Install
    data object Done : Install
    class Failed(val why: String) : Install
}

/** Dusk's Modrinth pack browser, drawn in the Dusk+ window. Dusk does the searching and installing. */
@Composable
internal fun DuskPacksPage(header: @Composable () -> Unit) {
    val theme = OneConfigTheme.current
    var shaders by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val packs = remember { mutableStateListOf<DuskMenu.Pack>() }
    var total by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    val installs = remember { mutableStateMapOf<String, Install>() }
    val scope = rememberCoroutineScope()

    suspend fun load(offset: Int) {
        loading = true
        val page = withContext(Dispatchers.IO) { DuskMenu.packSearch(shaders, query, offset) }
        if (offset == 0) packs.clear()
        failed = page == null
        if (page != null) {
            packs.addAll(page.packs)
            total = page.total
        }
        loading = false
    }

    LaunchedEffect(shaders, query) {
        if (query.isNotBlank()) delay(SEARCH_DEBOUNCE)
        load(0)
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        header()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TabRow(
                listOf(TabItem(false, "Resource packs"), TabItem(true, "Shaders")),
                shaders,
                { shaders = it },
                style = TabStyle.Chips,
                size = ChipDefaults.size,
                fill = false,
            )
            Box(Modifier.weight(1f))
            SearchField(query, { query = it.take(MAX_PACK_QUERY) }, Modifier.width(240.dp), placeholder = "Search Modrinth", size = ControlSize.Regular)
            TextButton("Open folder", { DuskMenu.openPackFolder(shaders) })
        }
        if (shaders && DuskMenu.present && !DuskMenu.irisLoaded()) {
            Text("Shaders need Iris (OptiFine on 1.8.9), which isn't in this instance.", color = theme.mutedText, style = theme.typography.small)
        }
        when {
            packs.isEmpty() && loading -> EmptyState("Searching Modrinth…", Modifier.fillMaxSize(), icon = "search")
            packs.isEmpty() && failed -> EmptyState(
                "Couldn't reach Modrinth",
                Modifier.fillMaxSize(),
                icon = SOCIAL_ASSETS + "globe-01.svg",
                text = if (DuskMenu.present) "Check your connection and try again." else "Dusk Client isn't loaded.",
                onRetry = { scope.launch { load(0) } },
            )
            packs.isEmpty() -> EmptyState(
                if (query.isBlank()) "Nothing here" else "No packs match “$query”",
                Modifier.fillMaxSize(),
                icon = "search",
            )
            else -> ScrollContainer(rememberScrollState(), Modifier.fillMaxWidth().weight(1f), fadingEdges = true) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    packs.forEach { pack ->
                        key(pack.id) {
                            PackRow(pack, installs[pack.id]) {
                                installs[pack.id] = Install.Running
                                scope.launch {
                                    val why = withContext(Dispatchers.IO) { DuskMenu.packInstall(shaders, pack.id) }
                                    installs[pack.id] = if (why == null) Install.Done else Install.Failed(why)
                                }
                            }
                        }
                    }
                    if (packs.size < total) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            TextButton(if (loading) "Loading…" else "Load more", { scope.launch { load(packs.size) } }, enabled = !loading)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PackRow(pack: DuskMenu.Pack, install: Install?, onInstall: () -> Unit) {
    val theme = OneConfigTheme.current
    val icon = rememberRemoteImage(pack.icon)
    Card(Modifier.fillMaxWidth(), label = pack.title, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(IconSize).clip(theme.sideBarNavigationEntryShape).background(theme.mutedText.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                if (icon != null) {
                    Image(icon, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium)
                } else {
                    ThemedIcon(SOCIAL_ASSETS + "package-01.svg", theme.mutedText, 20.dp)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        pack.title,
                        Modifier.weight(1f, fill = false),
                        style = theme.typography.body.copy(fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false,
                    )
                    Text(
                        "by ${pack.author} · ${downloads(pack.downloads)}",
                        color = theme.mutedText,
                        style = theme.typography.small,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        softWrap = false,
                    )
                }
                Text(
                    if (install is Install.Failed) install.why else pack.description,
                    color = theme.mutedText,
                    style = theme.typography.small,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(
                when (install) {
                    Install.Running -> "Installing…"
                    Install.Done -> "Installed"
                    is Install.Failed -> "Retry"
                    null -> "Install"
                },
                onInstall,
                Modifier.height(30.dp),
                style = if (install == null) ControlStyle.Primary else ControlStyle.Secondary,
                enabled = install == null || install is Install.Failed,
            )
        }
    }
}

private fun downloads(count: Long): String = when {
    count >= 1_000_000 -> "%.1fM downloads".format(count / 1_000_000.0)
    count >= 1_000 -> "%.1fK downloads".format(count / 1_000.0)
    else -> "$count downloads"
}
