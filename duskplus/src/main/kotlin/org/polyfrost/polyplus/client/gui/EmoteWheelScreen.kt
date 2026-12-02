@file:OptIn(ExperimentalOneConfigUiApi::class)

package org.polyfrost.polyplus.client.gui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import org.apache.logging.log4j.LogManager
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.Icon
import org.polyfrost.oneconfig.api.ui.v1.components.PageDots
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.polyplus.client.gui.menuwardrobe.EmoteStillArt
import org.polyfrost.oneconfig.api.ui.v1.components.RadialMenuItem
import org.polyfrost.polyplus.client.PolyPlusClient
import org.polyfrost.polyplus.client.cosmetics.CosmeticCatalog
import org.polyfrost.polyplus.client.cosmetics.CosmeticService
import org.polyfrost.polyplus.client.emotes.EmoteWheelKeybind
import org.polyfrost.polyplus.client.emotes.EmoteWheels

private const val EMOTE_ICON = "assets/polyplus/mainmenu/play-circle.svg"
private const val PIXEL_EMOTE_ICON = "/assets/oneconfig/ico/minecraft/star.svg"
private const val EMPTY_ICON = "assets/polyplus/mainmenu/plus.svg"

object EmoteWheelOverlay {
    private val logger = LogManager.getLogger("polyplus/emote-wheel")

    fun open(): Boolean = WheelOverlay.open(
        WheelSession(
            held = EmoteWheelKeybind::isHeld,
            onPick = ::play,
            onScroll = { step -> EmoteWheels.cycle(step) },
            content = { session -> EmoteWheelContent(session) },
        ),
    )

    private fun play(slot: Int) {
        val emoteId = EmoteWheels.slots(EmoteWheels.activeIndex).getOrNull(slot) ?: return
        PolyPlusClient.SCOPE.launch {
            CosmeticService.playEmote(emoteId).onFailure { logger.error("Failed to play emote {}", emoteId, it) }
        }
    }
}

@Composable
private fun EmoteWheelContent(session: WheelSession) {
    val wheelIndex = EmoteWheels.activeIndex
    val wheelCount = EmoteWheels.wheelCount
    val slotIds = remember(wheelIndex, wheelCount) { EmoteWheels.slots(wheelIndex) }
    val emoteIcon = if (isMinecraftTheme) PIXEL_EMOTE_ICON else EMOTE_ICON
    val entries = remember(slotIds, emoteIcon) {
        slotIds.map { id ->
            val definition = id?.let(CosmeticCatalog::getEmoteDefinition)
            if (definition == null) {
                RadialMenuItem(label = "Empty", icon = EMPTY_ICON, enabled = false)
            } else {
                RadialMenuItem(label = definition.name, icon = emoteIcon, detail = "Release to play")
            }
        }
    }
    val empty = entries.none { it.enabled }
    val title = if (empty) "No emotes yet" else "Emotes"
    val subtitle = when {
        empty -> null
        wheelCount > 1 -> "Wheel ${wheelIndex + 1} of $wheelCount · Scroll for more"
        else -> null
    }
    HudRadialMenu(
        items = entries,
        session = session,
        title = title,
        subtitle = subtitle,
        below = if (wheelCount > 1) {
            { PageDots(wheelCount, wheelIndex, framed = true, glass = liquidGlassTheme && hudBackdropGlass) }
        } else {
            null
        },
        slot = { item, index, _, tint -> EmoteSlot(item, slotIds.getOrNull(index), emoteIcon, tint) },
    )
}

/** each slot shows you mid-emote, so the wheel reads at a glance */
@Composable
private fun EmoteSlot(item: RadialMenuItem, emoteId: Int?, emoteIcon: String, tint: Color) {
    val theme = OneConfigTheme.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (emoteId == null) {
            Icon(EMPTY_ICON, null, Modifier.size(20.dp), tint)
        } else {
            EmoteStillArt(emoteId, Modifier.size(44.dp)) { Icon(emoteIcon, null, Modifier.size(20.dp), tint) }
        }
        Text(item.label, color = tint, style = theme.typography.small, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.widthIn(max = 76.dp))
    }
}
