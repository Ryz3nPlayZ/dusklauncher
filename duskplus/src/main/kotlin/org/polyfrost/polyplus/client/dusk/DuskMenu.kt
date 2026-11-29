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

    /** Whether this Dusk build has a bridge method (1.8.9 has fewer pages' data). */
    fun has(name: String): Boolean = api?.methods?.any { it.name == name } == true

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

    class MediaFile(val path: String, val title: String, val info: String)

    /** Blocks on the disk: tab 0 screenshots, 1 videos, 2 clips, 3 replays, newest first. */
    fun media(tab: Int): List<MediaFile> = (call("media", tab) as? List<*>).orEmpty().mapNotNull { row ->
        val c = row as? Array<*> ?: return@mapNotNull null
        if (c.size < 3) return@mapNotNull null
        MediaFile(c[0] as String, c[1] as String, c[2] as String)
    }

    /** Blocks on the disk: a screenshot, or a video's or recording's thumbnail. */
    fun mediaImage(tab: Int, path: String): ByteArray? = call("mediaImage", tab, path) as? ByteArray

    fun deleteMedia(tab: Int, path: String): String = call("deleteMedia", tab, path) as? String ?: "Couldn't delete it."

    fun openMedia(path: String) {
        call("openMedia", path)
    }

    fun openMediaFolder(tab: Int) {
        call("openMediaFolder", tab)
    }

    fun canWatchMedia(): Boolean = call("canWatchMedia") == true

    /** Null once the replay viewer opens, else why it didn't. */
    fun watchMedia(path: String): String? = if (api == null) "Dusk Client isn't loaded." else call("watchMedia", path) as? String

    fun mediaStatus(tab: Int): String? = call("mediaStatus", tab) as? String

    fun mediaEmpty(tab: Int): Pair<String, String> {
        val a = call("mediaEmpty", tab) as? Array<*>
        return (a?.getOrNull(0) as? String ?: "Nothing here yet") to (a?.getOrNull(1) as? String ?: "")
    }

    class MediaSetting(val kind: String, val label: String, val help: String, val choices: List<Pair<String, String>>, val current: String, val enabled: Boolean)

    fun mediaSettings(): List<MediaSetting> = (call("mediaSettings") as? List<*>).orEmpty().mapNotNull { row ->
        val c = row as? Array<*> ?: return@mapNotNull null
        if (c.size < 6) return@mapNotNull null
        val choices = (c[3] as? Array<*>).orEmpty().mapNotNull { o -> (o as? Array<*>)?.let { it[0] as String to it[1] as String } }
        MediaSetting(c[0] as String, c[1] as String, c[2] as String, choices, c[4] as String, c[5] == true)
    }

    fun setMediaSetting(index: Int, value: String) {
        call("setMediaSetting", index, value)
    }

    /** Remembers the picks, so [stylesClosed] reloads the game's resources only when they changed. */
    fun stylesOpened() {
        call("stylesOpened")
    }

    fun stylesClosed() {
        call("stylesClosed")
    }

    /** Blocks on the disk: reads the styles folder. */
    fun scanStyles() {
        call("scanStyles")
    }

    class StyleCategory(val id: String, val name: String, val set: Boolean)

    fun styleCategories(): List<StyleCategory> = (call("styleCategories") as? List<*>).orEmpty().mapNotNull { row ->
        val c = row as? Array<*> ?: return@mapNotNull null
        if (c.size < 3) return@mapNotNull null
        StyleCategory(c[0] as String, c[1] as String, c[2] == true)
    }

    fun styleCategoryIcon(id: String): ByteArray? = call("styleCategoryIcon", id) as? ByteArray

    /** [file] is "" for Default, the first in each list. */
    class Style(val file: String, val name: String, val addon: Boolean, val picked: Boolean)

    fun styles(category: String): List<Style> = (call("styles", category) as? List<*>).orEmpty().mapNotNull { row ->
        val c = row as? Array<*> ?: return@mapNotNull null
        if (c.size < 4) return@mapNotNull null
        Style(c[0] as String, c[1] as String, c[2] == true, c[3] == true)
    }

    fun styleIcon(file: String): ByteArray? = call("styleIcon", file) as? ByteArray

    fun pickStyle(category: String, file: String) {
        call("pickStyle", category, file)
    }

    fun styleStatus(category: String): String = call("styleStatus", category) as? String ?: ""

    /** {id, name, swatch ARGB}; "" is the category's own colours. */
    fun styleLooks(): List<Triple<String, String, Int>> = (call("styleLooks") as? List<*>).orEmpty().mapNotNull { row ->
        val c = row as? Array<*> ?: return@mapNotNull null
        if (c.size < 3) return@mapNotNull null
        Triple(c[0] as String, c[1] as String, c[2] as Int)
    }

    /** "" for none, a preset id, or "#RRGGBB". */
    fun styleLook(category: String): String = call("styleLook", category) as? String ?: ""

    fun setStyleLook(category: String, id: String) {
        call("setStyleLook", category, id)
    }

    /** Null where the crystal see-through setting doesn't apply. */
    fun styleSeeThrough(category: String): String? = call("styleSeeThrough", category) as? String

    fun cycleStyleSeeThrough() {
        call("cycleStyleSeeThrough")
    }

    fun styleSetups(): List<String> = (call("styleSetups") as? List<*>).orEmpty().filterIsInstance<String>()

    fun saveStyleSetup(): String? = call("saveStyleSetup") as? String

    fun useStyleSetup(name: String) {
        call("useStyleSetup", name)
    }

    fun deleteStyleSetup(name: String) {
        call("deleteStyleSetup", name)
    }

    fun openStylesFolder() {
        call("openStylesFolder")
    }

    /** One stat entry; [values] line up with the tab's stat names, [shown] is the general tab's formatted number. */
    class Stat(val name: String, val id: String, val mod: String, val kind: String, val values: IntArray, val shown: String, val block: Boolean, val icon: String) {
        val total: Long get() = values.fold(0L) { a, v -> a + v }
    }

    /** A Stats tab: 0 general, 1 items, 2 mobs; empty outside a world. [rebuild] re-reads the list, which for mobs follows the kills. */
    fun stats(tab: Int, rebuild: Boolean): List<Stat> = (call("stats", tab, rebuild) as? List<*>).orEmpty().mapNotNull { row ->
        val c = row as? Array<*> ?: return@mapNotNull null
        if (c.size < 8) return@mapNotNull null
        Stat(c[0] as String, c[1] as String, c[2] as String, c[3] as String, c[4] as IntArray, c[5] as String, c[6] == true, c[7] as String)
    }

    fun statIcon(itemId: String): ByteArray? = call("statIcon", itemId) as? ByteArray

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
