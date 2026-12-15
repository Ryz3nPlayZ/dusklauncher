@file:OptIn(ExperimentalOneConfigUiApi::class)

package org.polyfrost.polyplus.client.gui

import androidx.compose.runtime.Composable
import net.minecraft.client.gui.screens.Screen
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.polyplus.client.gui.menuwardrobe.WardrobePage

/** The home menu's wardrobe, full screen over whatever opened it (pause menu, keybind, Dusk menu). */
class WardrobeOverlayScreen(previousScreen: Screen?) : OverlayScreen(previousScreen) {
    //? if > 1.8.9 {
    override fun isPauseScreen(): Boolean = previous?.isPauseScreen == true
    //?} else {
    /*override fun shouldPauseGame(): Boolean = previous?.shouldPauseGame() == true
    *///?}

    @Composable
    override fun content(onClose: () -> Unit) {
        WardrobePage(onBack = onClose, onMarketplace = {})
    }
}
