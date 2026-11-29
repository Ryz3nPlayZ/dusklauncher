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

    class ToggleKey(val id: String, val name: String, val keyId: String, val label: String)

    /** Each module's toggle key; empty with a Dusk too old to have them. */
    fun toggleKeys(): List<ToggleKey> = (call("toggleKeys") as? List<*>).orEmpty().mapNotNull { row ->
        val cells = row as? Array<*> ?: return@mapNotNull null
        if (cells.size < 4) return@mapNotNull null
        ToggleKey(cells[0] as String, cells[1] as String, cells[2] as String, cells[3] as String)
    }

    /** False for a key a toggle can't hold (a mouse button). */
    fun setToggleKey(id: String, keyName: String): Boolean = call("setToggleKey", id, keyName) == true

    fun resetToggleKey(id: String) {
        call("resetToggleKey", id)
    }

    fun clearToggleKey(id: String) {
        call("clearToggleKey", id)
    }

    class Pack(val id: String, val title: String, val author: String, val description: String, val downloads: Long, val icon: String?)

    class PackPage(val total: Int, val packs: List<Pack>)

    /** Blocks on Modrinth; null when it couldn't be reached. */
    fun packSearch(shaders: Boolean, query: String, offset: Int): PackPage? {
        val result = call("packSearch", shaders, query, offset) as? Array<*> ?: return null
        val packs = (result.getOrNull(1) as? List<*>).orEmpty().mapNotNull { row ->
            val c = row as? Array<*> ?: return@mapNotNull null
            if (c.size < 6) return@mapNotNull null
            Pack(c[0] as String, c[1] as String, c[2] as String, c[3] as String, (c[4] as String).toLongOrNull() ?: 0, (c[5] as String).ifEmpty { null })
        }
        return PackPage(result[0] as? Int ?: 0, packs)
    }

    /** Blocks on Modrinth; null when the pack installed, else why it didn't. */
    fun packInstall(shaders: Boolean, id: String): String? =
        if (api == null) "Dusk Client isn't loaded." else call("packInstall", shaders, id) as? String

    fun irisLoaded(): Boolean = call("irisLoaded") == true

    fun openPackFolder(shaders: Boolean) {
        call("openPackFolder", shaders)
    }

    class Preference(val id: String, val label: String, val text: Boolean)

    fun preferences(): List<Preference> = (call("preferences") as? List<*>).orEmpty().mapNotNull { row ->
        val cells = row as? Array<*> ?: return@mapNotNull null
        if (cells.size < 3) return@mapNotNull null
        Preference(cells[0] as String, cells[1] as String, cells[2] == "text")
    }

    fun preference(id: String): Any? = call("preference", id)

    fun setPreference(id: String, value: Any) {
        call("setPreference", id, value)
    }

    /** The Performance page's rows for "OVERVIEW", "CLIENT" or "THREADS", each starting with its kind (see Dusk's PerfReport). */
    fun perf(tab: String, live: Boolean): List<Array<*>> = (call("perf", tab, live) as? List<*>).orEmpty().filterIsInstance<Array<*>>()

    fun perfHasPlay(): Boolean = call("perfHasPlay") == true

    class Waypoint(val name: String, val info: String, val color: Int, val shown: Boolean)

    /** This world's waypoints; the others below take a waypoint's place in this list. */
    fun waypoints(): List<Waypoint> = (call("waypoints") as? List<*>).orEmpty().mapNotNull { row ->
        val c = row as? Array<*> ?: return@mapNotNull null
        if (c.size < 4) return@mapNotNull null
        Waypoint(c[0] as String, c[1] as String, c[2] as Int, c[3] == "shown")
    }

    fun canAddWaypoint(): Boolean = call("canAddWaypoint") == true

    fun addWaypoint(): Int = call("addWaypoint") as? Int ?: -1

    fun renameWaypoint(i: Int, name: String) {
        call("renameWaypoint", i, name)
    }

    fun moveWaypoint(i: Int, coords: String): Boolean = call("moveWaypoint", i, coords) == true

    fun recolorWaypoint(i: Int, step: Int) {
        call("recolorWaypoint", i, step)
    }

    fun toggleWaypoint(i: Int) {
        call("toggleWaypoint", i)
    }

    fun deleteWaypoint(i: Int) {
        call("deleteWaypoint", i)
    }

    class WaypointWorld(val key: String, val name: String, val count: Int)

    fun waypointWorlds(): List<WaypointWorld> = (call("waypointWorlds") as? List<*>).orEmpty().mapNotNull { row ->
        val c = row as? Array<*> ?: return@mapNotNull null
        if (c.size < 3) return@mapNotNull null
        WaypointWorld(c[0] as String, c[1] as String, c[2] as Int)
    }

    fun canImportWaypoints(): Boolean = call("canImportWaypoints") == true

    fun importWaypoints(key: String): Int = call("importWaypoints", key) as? Int ?: 0

    class Quest(val id: String, val title: String, val count: String, val fraction: Double, val coins: Long, val done: Boolean, val claimed: Boolean)

    class Streak(val days: Long, val todayMinutes: Long, val needMinutes: Long, val coins: Long, val done: Boolean, val claimed: Boolean, val cycle: LongArray, val cycleDay: Int)

    class Quests(
        val coins: Long, val claimable: Int, val dailyReset: Long, val weeklyReset: Long, val streak: Streak,
        val daily: List<Quest>, val weekly: List<Quest>, val achievements: List<Quest>, val readAt: Long = System.currentTimeMillis(),
    )

    /** Blocks on Dusk's server: the boards, or why they couldn't be read. */
    fun quests(): Result<Quests> = boards(call("quests"))

    /** Blocks on Dusk's server: coins paid and the boards after, or why it failed. */
    fun claimQuest(id: String): Result<Pair<Long, Quests>> {
        val r = call("claimQuest", id)
        val a = r as? Array<*> ?: return Result.failure(IllegalStateException(r as? String ?: "Dusk Client isn't loaded."))
        return boards(a.getOrNull(1)).map { (a[0] as? Long ?: 0L) to it }
    }

    private fun boards(r: Any?): Result<Quests> {
        val a = r as? Array<*> ?: return Result.failure(IllegalStateException(r as? String ?: "Dusk Client isn't loaded."))
        return runCatching {
            val s = a[4] as Array<*>
            val rows = { i: Int ->
                (a[i] as List<*>).map { q ->
                    val c = q as Array<*>
                    Quest(c[0] as String, c[1] as String, c[2] as String, c[3] as Double, c[4] as Long, c[5] == true, c[6] == true)
                }
            }
            Quests(
                a[0] as Long, a[1] as Int, a[2] as Long, a[3] as Long,
                Streak(s[0] as Long, s[1] as Long, s[2] as Long, s[3] as Long, s[4] == true, s[5] == true, s[6] as LongArray, s[7] as Int),
                rows(5), rows(6), rows(7),
            )
        }
    }

    /** Tells Dusk which sidebar entries Dusk+ draws, so Dusk's own pages hand them back here. */
    fun setDrawn(entries: List<String>) {
        call("setDrawn", entries)
    }

    /** The entry one of Dusk's pages asked this window to show, once. */
    fun takeWanted(): String? = call("takeWanted") as? String

    fun sectionLabel(section: String): String = call("sectionLabel", section) as? String ?: section

    fun lastTab(): String? = call("lastTab") as? String

    /** Opens a Dusk page over [parent]; false when it couldn't (no world for a world page). */
    fun openPage(entry: String, parent: Any?): Boolean = call("openPage", entry, parent) == true

    fun isModuleWindow(screen: Any?): Boolean = screen != null && call("isModuleWindow", screen) == true

    fun parentOf(screen: Any?): Any? = call("parentOf", screen)

    fun isMenuKey(key: Int, scancode: Int): Boolean = call("isMenuKey", key, scancode) == true
}
