package org.polyfrost.polyplus.client.gui.screens.dusk

//? if > 1.8.9 {
import net.minecraft.client.gui.screens.Screen
//?} else {
/*import net.minecraft.client.gui.screen.Screen
*///?}
import org.polyfrost.polyplus.client.dusk.DuskMenu
import org.polyfrost.polyplus.client.gui.screens.Routed

/**
 * Swaps Dusk's module window for [DuskMenuScreen]. Dusk opens its window from Right Shift, its
 * title-screen button and every page's back button; all of them land here. Dusk's other pages
 * (and its window, when Dusk+ isn't loaded) are left alone.
 */
internal object DuskRoutes {
    fun route(screen: Screen): Routed? {
        if (!DuskMenu.present || !DuskMenu.isModuleWindow(screen)) return null
        val parent = DuskMenu.parentOf(screen) as? Screen
        // a page's back button: return to the menu it was opened from instead of stacking a new one
        if (parent is DuskMenuScreen) return Routed.show(parent.also { it.open(DuskMenu.takeWanted()) })
        return Routed.show(DuskMenuScreen(parent))
    }
}
