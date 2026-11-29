package org.polyfrost.polyplus.client.dusk

import org.apache.logging.log4j.LogManager
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

/**
 * Dusk: DuskClient's `DuskApi`, reached by name. Dusk keeps the modules and pages; Dusk+ draws
 * the menu from what this returns. Without DuskClient (or with one too old to have the class)
 * everything here is empty, false or null and Dusk+ leaves the menu alone.
 */
object DuskMenu {
    private val logger = LogManager.getLogger("Dusk/Menu")
    private val api: Class<*>? = runCatching { Class.forName("dev.dusk.client.gui.DuskApi") }.getOrNull()
    private val methods = ConcurrentHashMap<String, Method>()

    val present: Boolean get() = api != null

    class Page(val section: String, val entry: String, val label: String, val world: Boolean)

    private fun call(name: String, vararg args: Any?): Any? {
        val type = api ?: return null
        return runCatching {
            val method = methods.getOrPut("$name/${args.size}") {
                type.methods.first { it.name == name && it.parameterCount == args.size }
            }
            method.invoke(null, *args)
        }.onFailure { logger.debug("Dusk: DuskApi.{} failed", name, it) }.getOrNull()
    }

    fun modules(): List<String> = (call("modules") as? List<*>).orEmpty().filterIsInstance<String>()

    fun name(id: String): String = call("name", id) as? String ?: id

    fun description(id: String): String = call("description", id) as? String ?: ""

    /** HUD, RENDER, MOVEMENT or UTILITY. */
    fun category(id: String): String = call("category", id) as? String ?: "UTILITY"

    fun isNew(id: String): Boolean = call("isNew", id) == true

    fun enabled(id: String): Boolean = call("enabled", id) == true

    fun blocked(id: String): Boolean = call("blocked", id) == true

    fun setEnabled(id: String, on: Boolean) {
        call("setEnabled", id, on)
    }

    fun searchText(id: String): String = call("searchText", id) as? String ?: id

    fun pages(): List<Page> = (call("pages") as? List<*>).orEmpty().mapNotNull { row ->
        val cells = row as? Array<*> ?: return@mapNotNull null
        if (cells.size < 4) return@mapNotNull null
        Page(cells[0] as String, cells[1] as String, cells[2] as String, cells[3] == "world")
    }

    fun sectionLabel(section: String): String = call("sectionLabel", section) as? String ?: section

    fun lastTab(): String? = call("lastTab") as? String

    /** Opens a Dusk page over [parent]; false when it couldn't (no world for a world page). */
    fun openPage(entry: String, parent: Any?): Boolean = call("openPage", entry, parent) == true

    fun isModuleWindow(screen: Any?): Boolean = screen != null && call("isModuleWindow", screen) == true

    fun parentOf(screen: Any?): Any? = call("parentOf", screen)

    fun isMenuKey(key: Int, scancode: Int): Boolean = call("isMenuKey", key, scancode) == true
}
