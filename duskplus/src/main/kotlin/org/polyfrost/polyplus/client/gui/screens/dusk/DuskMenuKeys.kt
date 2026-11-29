package org.polyfrost.polyplus.client.gui.screens.dusk

//? if > 1.8.9 {
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents
//?}
import org.polyfrost.polyplus.client.dusk.DuskMenu

/** Dusk's menu key (Right Shift unless rebound) closes Dusk's menu the way it opened it. */
internal object DuskMenuKeys {
    private var installed = false

    fun install() {
        if (installed) return
        installed = true
        //? if > 1.8.9 {
        ScreenEvents.AFTER_INIT.register { _, screen, _, _ ->
            if (screen !is DuskMenuScreen) return@register
            //? if >= 26.3 {
            ScreenKeyboardEvents.allowKeyPress(screen).register { _, event -> !pressed(screen, event.key(), event.keycode()) }
            //?} else if >= 1.21.10 {
            /*ScreenKeyboardEvents.allowKeyPress(screen).register { _, event -> !pressed(screen, event.key(), event.scancode()) }
            *///?} else {
            /*ScreenKeyboardEvents.allowKeyPress(screen).register { _, key, scancode, _ -> !pressed(screen, key, scancode) }
            *///?}
        }
        //?}
    }

    /** True when the key closed the menu. Typing in the search box (a capital) never does. */
    private fun pressed(screen: DuskMenuScreen, key: Int, scancode: Int): Boolean {
        if (screen.query.isNotEmpty() || !DuskMenu.isMenuKey(key, scancode)) return false
        screen.back()
        return true
    }
}
