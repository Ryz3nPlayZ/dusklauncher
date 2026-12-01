@file:OptIn(ExperimentalOneConfigUiApi::class)

package org.polyfrost.polyplus.client.gui.screens.dusk

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import org.polyfrost.oneconfig.internal.ui.screens.Themes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mojang.blaze3d.platform.InputConstants
//? if > 1.8.9 {
import net.minecraft.client.gui.screens.Screen
//?} else {
/*import net.minecraft.client.gui.screen.Screen
*///?}
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.a11y.notFocusable
import org.polyfrost.oneconfig.api.ui.v1.components.Badge
import org.polyfrost.oneconfig.api.ui.v1.components.BadgeTone
import org.polyfrost.oneconfig.api.ui.v1.components.Card
import org.polyfrost.oneconfig.api.ui.v1.components.ControlSize
import org.polyfrost.oneconfig.api.ui.v1.components.Divider
import org.polyfrost.oneconfig.api.ui.v1.components.EmptyState
import org.polyfrost.oneconfig.api.ui.v1.components.EscapeCloses
import org.polyfrost.oneconfig.api.ui.v1.components.IconButton
import org.polyfrost.oneconfig.api.ui.v1.components.ProvidePopupSounds
import org.polyfrost.oneconfig.api.ui.v1.components.ScrollContainer
import org.polyfrost.oneconfig.api.ui.v1.components.SearchField
import org.polyfrost.oneconfig.api.ui.v1.components.SectionHeader
import org.polyfrost.oneconfig.api.ui.v1.components.SelectionDefaults
import org.polyfrost.oneconfig.api.ui.v1.components.Switch
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TooltipPlacement
import org.polyfrost.oneconfig.api.ui.v1.components.selectableRow
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.oneconfig.internal.ui.api.ConfigRegistry
import org.polyfrost.oneconfig.internal.ui.screens.ConfigScreen
import org.polyfrost.oneconfig.internal.ui.shell.LocalShell
import org.polyfrost.oneconfig.internal.ui.shell.ShellController
import org.polyfrost.polyplus.client.dusk.DuskMenu
import org.polyfrost.polyplus.client.dusk.DuskModules
import org.polyfrost.polyplus.client.gui.PolyPlusCosmeticsScreen
import org.polyfrost.polyplus.client.gui.SOCIAL_ASSETS
import org.polyfrost.polyplus.client.gui.SocialWindowScrim
import org.polyfrost.polyplus.client.gui.ThemedIcon
import org.polyfrost.polyplus.client.gui.gamesocial.SocialWindow
import org.polyfrost.polyplus.client.gui.gamesocial.SocialWindowState
import org.polyfrost.polyplus.client.gui.lobbyshell.BackButton
import org.polyfrost.polyplus.client.gui.lobbyshell.LobbyIcon
import org.polyfrost.polyplus.client.gui.lobbyshell.PageTitle
import org.polyfrost.polyplus.client.gui.screens.ScreenRouter
import org.polyfrost.polyplus.client.gui.screens.ShellScreen
import org.polyfrost.polyplus.client.gui.screens.rememberReveal
import org.polyfrost.polyplus.client.gui.screens.settings.InputPageScroll
import org.polyfrost.polyplus.client.gui.screens.settings.KeyBindsKeymap
import org.polyfrost.polyplus.client.gui.screens.settings.KeyBindsSection
import org.polyfrost.polyplus.client.gui.screens.settings.KeyBindsState
import org.polyfrost.polyplus.client.gui.screens.settings.OneClientConfigs
import org.polyfrost.polyplus.client.gui.screens.settings.OneClientSettingsPages
import org.polyfrost.polyplus.client.gui.screens.settings.rememberRefresh
import org.polyfrost.polyplus.client.gui.screens.shellSurface
import org.polyfrost.polyplus.client.utils.ClientPlatform

// Dusk's own window proportions, which fit the module grid better than the short settings modal
private const val WIDTH_SHARE = 0.86f
private const val HEIGHT_SHARE = 0.84f
private const val GROW = 0.04f
private const val MAX_QUERY = 64
private val RailWidth = 212.dp
private val RailRowHeight = 36.dp
private val HeaderHeight = 38.dp
private val CardMinWidth = 230.dp
private val CardHeight = 108.dp
private val GridGap = 10.dp

private val MODULE_ENTRIES = listOf("ALL", "NEW", "HUD", "RENDER", "MOVEMENT", "UTILITY")
private val CATEGORY_ORDER = listOf("HUD", "RENDER", "MOVEMENT", "UTILITY")

// Dusk pages drawn here; the rest still open Dusk's own screen
// each page Dusk+ draws, with the bridge method its data needs; a Dusk without it keeps its own screen
private val IN_WINDOW = mapOf(
    "FRIENDS" to null, "PACKS" to "packSearch", "KEYBINDS" to null, "PREFERENCES" to null,
    "PERFORMANCE" to "perf", "WAYPOINTS" to "waypoints", "QUESTS" to "quests", "MEDIA" to "media",
    "STYLES" to "styleCategories", "STATS" to "stats", "THEMES" to null, "WARDROBE" to null,
).filter { (_, needs) -> needs == null || DuskMenu.has(needs) }.keys.toList()

// Dusk+'s own settings trees, drawn as the rail's last section so there is one Dusk Client window
private const val CLIENT = "CLIENT:"
private const val CLIENT_SECTION = "Client"
private const val CONFIG_PREFIX = "oneclient:config:"

private fun iconOf(entry: String): String = if (entry.startsWith(CLIENT)) OneClientConfigs.icon(entry.removePrefix(CLIENT)) else when (entry) {
    "ALL" -> "dots-grid"
    "NEW" -> "star"
    "HUD" -> "hud"
    "RENDER" -> "eye"
    "MOVEMENT" -> "move"
    "UTILITY" -> "spanner"
    "STYLES" -> "paintbrush"
    "PACKS" -> SOCIAL_ASSETS + "package-01.svg"
    "WARDROBE" -> SOCIAL_ASSETS + "user-01.svg"
    "LAYOUT" -> "layers"
    "FRIENDS" -> SOCIAL_ASSETS + "users-01.svg"
    "QUESTS" -> "star-filled"
    "MEDIA" -> SOCIAL_ASSETS + "image-01.svg"
    "WAYPOINTS" -> SOCIAL_ASSETS + "globe-01.svg"
    "STATS" -> "clipboard"
    "PERFORMANCE" -> "lightning-01"
    "KEYBINDS" -> "keyboard"
    "THEMES" -> SOCIAL_ASSETS + "moon-star.svg"
    else -> "settings"
}

/**
 * Dusk's menu drawn by Dusk+: Dusk's sidebar, sections and modules in a OneClient-style window
 * at Dusk's proportions. Modules, Friends, Packs and Keybinds are shown here; every other sidebar
 * entry opens Dusk's own page, whose back button returns to this window.
 */
class DuskMenuScreen(parent: Screen?, start: String? = null) : ShellScreen(ScreenRouter.fallbackShell(), parent) {
    override val title: String get() = "Dusk Client"

    override val chrome: Boolean get() = false

    internal var entry by mutableStateOf(start ?: startEntry())
    internal var module by mutableStateOf<String?>(null)
    internal var query by mutableStateOf("")

    /** Bumped after a switch flips, so cards re-read the module's state from Dusk. */
    internal var revision by mutableIntStateOf(0)

    /** The Friends page's window while it's shown, for its Esc and Enter. */
    internal var social: SocialWindowState? = null

    override fun handleKeyPressed(key: Int, modifiers: Int): Boolean {
        val window = social?.takeIf { entry == "FRIENDS" && module == null }
        val handled = when (key) {
            InputConstants.KEY_ESCAPE -> window?.escape() == true
            InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> window?.enter() == true
            else -> false
        }
        return handled || super.handleKeyPressed(key, modifiers)
    }

    init {
        DuskMenuKeys.install()
        DuskMenu.setDrawn(IN_WINDOW)
    }

    /** Shows [wanted] when one of Dusk's pages sent its sidebar click here. */
    internal fun open(wanted: String?) {
        if (wanted == null || (wanted !in MODULE_ENTRIES && wanted !in IN_WINDOW)) return
        entry = wanted
        module = null
        query = ""
    }

    @Composable
    override fun Body() {
        DuskMenuWindow(this)
    }

    private fun startEntry(): String {
        DuskMenu.takeWanted()?.let { if (it in IN_WINDOW) return it }
        val last = DuskMenu.lastTab()
        return when {
            last == "MISC" -> "UTILITY"
            last != null && last in MODULE_ENTRIES -> last
            else -> "ALL"
        }
    }
}

@Composable
private fun DuskMenuWindow(screen: DuskMenuScreen) {
    val reveal = rememberReveal()
    Box(
        Modifier
            .fillMaxSize()
            .background(SocialWindowScrim)
            .notFocusable()
            .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }, onClick = screen::back),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            Modifier
                .fillMaxWidth(WIDTH_SHARE)
                .fillMaxHeight(HEIGHT_SHARE)
                .graphicsLayer {
                    val grow = 1f - GROW * (1f - reveal)
                    scaleX = grow
                    scaleY = grow
                }
                .shellSurface(screen.shell)
                .notFocusable()
                .clickable(indication = null, interactionSource = remember { MutableInteractionSource() }) {}
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Rail(screen, Modifier.width(RailWidth).fillMaxHeight())
            Divider(vertical = true)
            Box(Modifier.weight(1f).fillMaxHeight()) {
                val open = screen.module
                when {
                    open != null -> key(open) { ModulePage(screen, open) }
                    screen.entry == "FRIENDS" -> FriendsPage(screen)
                    screen.entry == "PACKS" -> DuskPacksPage { PageHeader(screen, "Packs") }
                    screen.entry == "KEYBINDS" -> KeybindsPage(screen)
                    screen.entry == "PREFERENCES" -> PreferencesPage(screen)
                    screen.entry == "PERFORMANCE" -> DuskPerformancePage { PageHeader(screen, "Performance") }
                    screen.entry == "WAYPOINTS" -> DuskWaypointsPage { PageHeader(screen, "Waypoints") }
                    screen.entry == "QUESTS" -> DuskQuestsPage { PageHeader(screen, "Quests") }
                    screen.entry == "MEDIA" -> DuskMediaPage { PageHeader(screen, "Media") }
                    screen.entry == "STYLES" -> DuskStylesPage { PageHeader(screen, "Styles") }
                    screen.entry == "STATS" -> DuskStatsPage { PageHeader(screen, "Stats") }
                    screen.entry == "THEMES" -> ThemesPage(screen)
                    screen.entry == "WARDROBE" -> WardrobePage(screen)
                    screen.entry.startsWith(CLIENT) -> key(screen.entry) { ClientConfigPage(screen, screen.entry.removePrefix(CLIENT)) }
                    else -> ModuleGrid(screen)
                }
            }
        }
    }
}

@Composable
private fun Rail(screen: DuskMenuScreen, modifier: Modifier) {
    val pages = remember { withClient(withThemes(DuskMenu.pages())) }
    val inWorld = ClientPlatform.inWorld()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().height(HeaderHeight).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            PageTitle("Dusk Client")
        }
        ScrollContainer(rememberScrollState(), Modifier.fillMaxWidth().weight(1f), fadingEdges = true) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                pages.filter { inWorld || !it.world }.groupBy { it.section }.entries.forEachIndexed { index, (section, members) ->
                    SectionHeader(
                        DuskMenu.sectionLabel(section),
                        Modifier.padding(start = 10.dp, bottom = 4.dp, top = if (index == 0) 0.dp else 14.dp),
                        contentPadding = PaddingValues(0.dp),
                    )
                    members.forEach { page ->
                        val local = page.entry in MODULE_ENTRIES || page.entry in IN_WINDOW || page.entry.startsWith(CLIENT)
                        val active = local && screen.entry == page.entry && screen.module == null && screen.query.isBlank()
                        RailRow(page.label, iconOf(page.entry), active, external = !local) {
                            if (local) {
                                screen.entry = page.entry
                                screen.module = null
                                screen.query = ""
                            } else {
                                DuskMenu.openPage(page.entry, screen)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RailRow(label: String, icon: String, active: Boolean, external: Boolean, onClick: () -> Unit) {
    val theme = OneConfigTheme.current
    val ink = SelectionDefaults.itemContentColor(active)
    Row(
        Modifier
            .fillMaxWidth()
            .height(RailRowHeight)
            .selectableRow(active, onClick, label, theme.sideBarNavigationEntryShape)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ThemedIcon(icon, ink, 16.dp)
        Text(
            label,
            Modifier.weight(1f),
            color = ink,
            style = theme.typography.body.copy(fontWeight = if (active) FontWeight.Medium else FontWeight.Normal),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = false,
        )
        if (external) LobbyIcon("chevron-right", SelectionDefaults.itemSecondaryColor(active, rest = theme.mutedText), 14.dp)
    }
}

private class Group(val title: String?, val ids: List<String>)

private fun groups(entry: String, query: String): List<Group> {
    val all = DuskMenu.modules()
    if (query.isNotBlank()) {
        val words = query.lowercase().split(' ').filter { it.isNotBlank() }
        val hits = all.filter { id -> DuskMenu.searchText(id).lowercase().let { text -> words.all(text::contains) } }
        return listOf(Group(null, hits))
    }
    return when (entry) {
        "ALL" -> {
            val byCategory = all.groupBy(DuskMenu::category)
            CATEGORY_ORDER.mapNotNull { cat -> byCategory[cat]?.let { Group(categoryLabel(cat), it) } }
        }
        "NEW" -> listOf(Group(null, all.filter(DuskMenu::isNew)))
        else -> listOf(Group(null, all.filter { DuskMenu.category(it) == entry }))
    }
}

private fun categoryLabel(category: String): String = category.lowercase().replaceFirstChar { it.uppercase() }.let {
    if (it == "Hud") "HUD" else it
}

@Composable
private fun ModuleGrid(screen: DuskMenuScreen) {
    val theme = OneConfigTheme.current
    val query = screen.query
    if (query.isNotBlank()) EscapeCloses { screen.query = "" }
    val groups = remember(screen.entry, query) { groups(screen.entry, query) }
    val count = groups.sumOf { it.ids.size }
    // the menu opens ready to type: Enter toggles the first hit
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val toggleFirst: () -> Unit = {
        groups.firstNotNullOfOrNull { it.ids.firstOrNull() }?.takeIf { query.isNotBlank() && !DuskMenu.blocked(it) }?.let { id ->
            DuskMenu.setEnabled(id, !DuskMenu.enabled(id))
            screen.revision++
        }
    }
    val heading = if (query.isNotBlank()) "Search" else when (screen.entry) {
        "ALL" -> "All modules"
        "NEW" -> "New"
        else -> categoryLabel(screen.entry)
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth().height(HeaderHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PageTitle(heading)
            Text(
                if (count == 1) "1 module" else "$count modules",
                Modifier.weight(1f),
                color = theme.mutedText,
                style = theme.typography.small,
                maxLines = 1,
                softWrap = false,
            )
            SearchField(
                query, { screen.query = it.take(MAX_QUERY) }, Modifier.width(240.dp),
                placeholder = "Search modules", onSubmit = toggleFirst, size = ControlSize.Regular, focusRequester = focus,
            )
            CloseButton(screen)
        }
        if (count == 0) {
            EmptyState(
                if (query.isNotBlank()) "No modules match “$query”" else "Nothing here yet",
                Modifier.fillMaxSize(),
                icon = if (query.isNotBlank()) "search" else iconOf(screen.entry),
                text = if (DuskMenu.present) null else "Dusk Client isn't loaded.",
            )
            return@Column
        }
        ScrollContainer(rememberScrollState(), Modifier.fillMaxWidth().weight(1f), fadingEdges = true) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = ((maxWidth + GridGap) / (CardMinWidth + GridGap)).toInt().coerceAtLeast(1)
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(GridGap)) {
                    groups.forEachIndexed { index, group ->
                        if (group.title != null) {
                            SectionHeader(
                                group.title,
                                Modifier.padding(start = 2.dp, top = if (index == 0) 0.dp else 10.dp),
                                contentPadding = PaddingValues(0.dp),
                            )
                        }
                        group.ids.chunked(columns).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GridGap)) {
                                row.forEach { id -> key(id) { ModuleCard(screen, id, Modifier.weight(1f)) } }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModuleCard(screen: DuskMenuScreen, id: String, modifier: Modifier) {
    val theme = OneConfigTheme.current
    val name = remember(id) { DuskMenu.name(id) }
    val description = remember(id) { DuskMenu.description(id) }
    val fresh = remember(id) { DuskMenu.isNew(id) }
    val settings = remember(id) { DuskModules.hasSettings(id) }
    val on = remember(id, screen.revision) { DuskMenu.enabled(id) }
    val blocked = remember(id, screen.revision) { DuskMenu.blocked(id) }
    val toggle: (Boolean) -> Unit = { value ->
        DuskMenu.setEnabled(id, value)
        screen.revision++
    }
    Card(
        modifier.height(CardHeight),
        onClick = { if (settings) screen.module = id else if (!blocked) toggle(!on) },
        label = name,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    name,
                    Modifier.weight(1f, fill = false),
                    style = theme.typography.body.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                )
                if (fresh) Badge("New", tone = BadgeTone.Accent)
            }
            Text(
                description,
                Modifier.weight(1f),
                color = theme.mutedText,
                style = theme.typography.small,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        blocked -> "Off on this server"
                        settings -> "Settings"
                        else -> ""
                    },
                    Modifier.weight(1f),
                    color = theme.mutedText,
                    style = theme.typography.small,
                    maxLines = 1,
                    softWrap = false,
                )
                if (settings && !blocked) LobbyIcon("chevron-right", theme.mutedText, 14.dp, Modifier.padding(end = 8.dp))
                Switch(on, toggle, enabled = !blocked, label = name, stateLabel = false)
            }
        }
    }
}

@Composable
private fun ModulePage(screen: DuskMenuScreen, id: String) {
    val theme = OneConfigTheme.current
    EscapeCloses { screen.module = null }
    val name = remember(id) { DuskMenu.name(id) }
    val description = remember(id) { DuskMenu.description(id) }
    val tree = remember(id) { DuskModules.moduleTree(id) }
    val shell = remember { ShellController() }
    val on = remember(id, screen.revision) { DuskMenu.enabled(id) }
    val blocked = remember(id, screen.revision) { DuskMenu.blocked(id) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth().height(HeaderHeight),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BackButton { screen.module = null }
            PageTitle(name, Modifier.weight(1f))
            Switch(on, { value: Boolean -> DuskMenu.setEnabled(id, value); screen.revision += 1 }, enabled = !blocked, label = name)
            CloseButton(screen)
        }
        if (description.isNotBlank()) {
            Text(description, Modifier.padding(start = 4.dp), color = theme.mutedText, style = theme.typography.small)
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (tree == null) {
                EmptyState("Nothing to set", Modifier.fillMaxSize(), icon = "settings", text = "This module only turns on and off.")
            } else {
                CompositionLocalProvider(LocalShell provides shell) {
                    ConfigScreen(tree, pageKey = "dusk-menu/$id")
                }
            }
        }
    }
}

// OneClient's UI themes sit in Dusk's rail, after Preferences (or last when Dusk has none)
private fun withThemes(pages: List<DuskMenu.Page>): List<DuskMenu.Page> {
    val at = pages.indexOfFirst { it.entry == "PREFERENCES" }
    val anchor = pages.getOrNull(at) ?: pages.lastOrNull() ?: return pages
    return pages.toMutableList().apply { add(if (at < 0) size else at + 1, DuskMenu.Page(anchor.section, "THEMES", "Themes", false)) }
}

private fun withClient(pages: List<DuskMenu.Page>): List<DuskMenu.Page> =
    pages + OneClientConfigs.entries().map { DuskMenu.Page(CLIENT_SECTION, CLIENT + it.id.removePrefix(CONFIG_PREFIX), it.label, false) }

@Composable
private fun ClientConfigPage(screen: DuskMenuScreen, id: String) {
    val title = remember(id) { OneClientConfigs.entries().firstOrNull { it.id == CONFIG_PREFIX + id }?.label ?: "Settings" }
    val revision = ConfigRegistry.revision
    val tree = remember(id, revision) { OneClientSettingsPages.tree(id) }
    val shell = remember { ShellController() }
    DisposableEffect(id) { onDispose { OneClientSettingsPages.save(id) } }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeader(screen, title)
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (tree == null) {
                EmptyState("These settings aren't loaded yet", Modifier.fillMaxSize(), icon = "settings")
            } else {
                CompositionLocalProvider(LocalShell provides shell) {
                    key(revision, tree) { ConfigScreen(tree, pageKey = "dusk-menu/client/$id", configId = id) }
                }
            }
        }
    }
}

// Dusk+'s wardrobe (catalog wearables, emotes, Dusk capes) in the window instead of a separate OneConfig page
@Composable
private fun WardrobePage(screen: DuskMenuScreen) {
    val shell = remember { ShellController() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeader(screen, "Wardrobe")
        Box(Modifier.fillMaxWidth().weight(1f)) {
            CompositionLocalProvider(LocalShell provides shell) { ProvidePopupSounds(false) { PolyPlusCosmeticsScreen() } }
        }
    }
}

@Composable
private fun ThemesPage(screen: DuskMenuScreen) {
    val shell = remember { ShellController() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeader(screen, "Themes")
        Box(Modifier.fillMaxWidth().weight(1f)) {
            CompositionLocalProvider(LocalShell provides shell) { Themes() }
        }
    }
}

@Composable
private fun PageHeader(screen: DuskMenuScreen, title: String) {
    Row(Modifier.fillMaxWidth().height(HeaderHeight), verticalAlignment = Alignment.CenterVertically) {
        PageTitle(title, Modifier.weight(1f))
        CloseButton(screen)
    }
}

@Composable
private fun FriendsPage(screen: DuskMenuScreen) {
    val window = remember { SocialWindowState(screen, false) }
    DisposableEffect(window) {
        screen.social = window
        onDispose { if (screen.social === window) screen.social = null }
    }
    SocialWindow(window, screen::back, embedded = true)
}

@Composable
private fun KeybindsPage(screen: DuskMenuScreen) {
    val refresh = rememberRefresh()
    val keys = remember { KeyBindsState() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeader(screen, "Keybinds")
        Box(Modifier.fillMaxWidth().weight(1f)) {
            InputPageScroll {
                KeyBindsKeymap(keys, refresh)
                KeyBindsSection(keys, refresh)
            }
        }
    }
}

@Composable
private fun PreferencesPage(screen: DuskMenuScreen) {
    val tree = remember { DuskModules.preferencesTree() }
    val shell = remember { ShellController() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeader(screen, "Preferences")
        Box(Modifier.fillMaxWidth().weight(1f)) {
            CompositionLocalProvider(LocalShell provides shell) {
                ConfigScreen(tree, pageKey = "dusk-menu/preferences")
            }
        }
    }
}

@Composable
private fun CloseButton(screen: DuskMenuScreen) {
    IconButton(SOCIAL_ASSETS + "x-close.svg", "Close", screen::back, tooltipPlacement = TooltipPlacement.BelowEnd)
}
