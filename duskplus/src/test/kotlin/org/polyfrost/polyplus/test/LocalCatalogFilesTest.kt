package org.polyfrost.polyplus.test

import com.google.gson.JsonParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.polyfrost.polyplus.client.bedrock.geometry.BedrockCubeFace
import org.polyfrost.polyplus.client.bedrock.geometry.BedrockGeometryParser
import org.polyfrost.polyplus.client.cosmetics.local.LocalChange
import org.polyfrost.polyplus.client.cosmetics.local.LocalCatalogFiles
import org.polyfrost.polyplus.client.cosmetics.local.LocalCosmetic
import org.polyfrost.polyplus.client.cosmetics.local.LocalGeometry
import org.polyfrost.polyplus.client.cosmetics.local.LocalRules
import org.polyfrost.polyplus.client.cosmetics.local.LocalSavedEquips
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.nio.file.Path

class LocalCatalogFilesTest {
    @TempDir
    lateinit var dir: Path

    private fun item(slot: String, key: String, geometry: String? = HAT, settings: String? = null, name: String? = "Cowboy Hat", alex: Boolean = false): Path {
        val folder = dir.resolve("cosmetics").resolve(slot).resolve(key)
        Files.createDirectories(folder)
        if (geometry != null) Files.writeString(folder.resolve("$key.geometry.steve.json"), geometry)
        if (alex) Files.writeString(folder.resolve("$key.geometry.alex.json"), geometry!!)
        if (settings != null) Files.writeString(folder.resolve("$key.settings.json"), settings)
        if (name != null) Files.writeString(folder.resolve("$key.cosmetic-metadata.json"), """{"display_name":{"en_us":"$name"}}""")
        return folder
    }

    private fun look(folder: Path, variant: String) {
        Files.createDirectories(folder.resolve("variants").resolve(variant))
        Files.writeString(folder.resolve("variants").resolve(variant).resolve("texture.png"), "png")
    }

    @Test
    fun `a cosmetic is read with its looks in the listed order and the rest after them`() {
        val folder = item(
            "hat", "cowboy_hat",
            settings = """[{"type":"VARIANTS","id":"UNUSED","enabled":true,"data":{"variants":[{"name":"black"},{"name":"beige"}]}}]""",
        )
        look(folder, "beige")
        look(folder, "black")
        look(folder, "brown")

        val scan = LocalCatalogFiles.scan(dir, setOf("hat"), 2_000_000, 1_000_000)

        val cosmetic = scan.cosmetics.single()
        assertEquals("cowboy_hat", cosmetic.key)
        assertEquals("hat", cosmetic.slotKey)
        assertEquals("Cowboy Hat", cosmetic.name)
        assertEquals(listOf("Black", "Beige", "Brown"), cosmetic.looks.map { it.label })
        assertEquals(listOf(LocalCatalogFiles.WIDE), cosmetic.models)
        assertEquals(2_000_000, cosmetic.groupId)
        // one definition per look, numbered in look order
        assertEquals(mapOf("Black" to mapOf("wide" to 1_000_000), "Beige" to mapOf("wide" to 1_000_001), "Brown" to mapOf("wide" to 1_000_002)), cosmetic.definitions)
        assertEquals(1_000_001, cosmetic.definitionId("Beige", LocalCatalogFiles.WIDE))
        assertEquals(1_000_000, cosmetic.definitionId(null, LocalCatalogFiles.WIDE), "no look asked for is the default look")
        assertEquals(1_000_000, cosmetic.definitionId("Purple", LocalCatalogFiles.WIDE), "a look that does not exist falls back to the default one")
    }

    @Test
    fun `a cosmetic with slim geometry gets a definition per look and model`() {
        item("top", "grunge_shirt", alex = true, name = null).let { Files.writeString(it.resolve("grunge_shirt.texture.png"), "png") }

        val cosmetic = LocalCatalogFiles.scan(dir, setOf("top"), 2_000_000, 1_000_000).cosmetics.single()

        assertEquals(listOf(LocalCatalogFiles.WIDE, LocalCatalogFiles.SLIM), cosmetic.models)
        assertEquals("Grunge shirt", cosmetic.name, "without metadata the folder's name is used")
        assertTrue(cosmetic.looks.single().texture.endsWith("grunge_shirt.texture.png"))
        assertEquals(1_000_001, cosmetic.definitionId(cosmetic.looks.single().label, LocalCatalogFiles.SLIM))
    }

    @Test
    fun `a cosmetic with nothing to draw, no texture, or in a slot that is not worn is left out`() {
        item("effect", "sparkles", geometry = """{"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":"geometry.sparkles","texture_width":64,"texture_height":64},"bones":[{"name":"root","pivot":[0,0,0]}]}]}""")
        item("hat", "ghost_hat", name = null).let { Files.delete(it.resolve("ghost_hat.geometry.steve.json")) }
        item("hat", "invisible_hat", name = null).let { Files.writeString(it.resolve("invisible_hat.geometry.steve.json"), HAT.replace("\"head\"", "\"hood\"")) }
        item("icon", "base_icon")

        val scan = LocalCatalogFiles.scan(dir, setOf("hat", "effect"), 2_000_000, 1_000_000)

        assertTrue(scan.cosmetics.isEmpty())
        assertEquals(setOf("effect/sparkles", "hat/ghost_hat", "hat/invisible_hat"), scan.skipped.keys)
    }

    @Test
    fun `the settings give the looks, the slots a cosmetic cannot share a loadout with, and the bones it hides`() {
        val file = item(
            "back", "cat_tail", name = null,
            settings = """
                [
                 {"type":"MUTUALLY_EXCLUSIVE","id":"UNUSED","enabled":true,"data":{"slots":["cape"]}},
                 {"type":"EXTERNAL_HIDDEN_BONE","id":"SPACE_SUIT","enabled":true,"data":{"backpack":true,"tail":false}},
                 {"type":"COSMETIC_BONE_HIDING","id":"UNUSED","enabled":true,"data":{"head":true}},
                 {"type":"COSMETIC_BONE_HIDING","id":"OFF_SUIT","enabled":false,"data":{"head":true}},
                 {"type":"VARIANTS","id":"UNUSED","enabled":true,"data":{"variants":[{"name":"pink"}]}}
                ]
            """.trimIndent(),
        ).resolve("cat_tail.settings.json")

        val rules = LocalCatalogFiles.readRules(file)

        assertEquals(listOf("pink"), rules.looks)
        assertEquals(setOf("CAPE"), rules.exclusiveSlots)
        assertEquals(mapOf("SPACE_SUIT" to setOf("backpack")), rules.hiddenBonesOf, "only rules that name another cosmetic hide bones")
        assertEquals(LocalRules(), LocalCatalogFiles.readRules(dir.resolve("nowhere.json")))
    }

    @Test
    fun `the equip file round-trips in the format the old mod wrote`() {
        val file = dir.resolve("config").resolve("essentialcosmetic.json")

        LocalCatalogFiles.writeEquips(file, LocalCatalogFiles.readEquips(file))
        assertEquals("{}", Files.readString(file).trim(), "an absent file reads as nothing worn and writes back empty")

        LocalCatalogFiles.writeEquips(file, LocalSavedEquips(mapOf("HAT" to "COWBOY_HAT"), mapOf("COWBOY_HAT" to "Brown")))
        assertEquals("""{"HAT":"COWBOY_HAT","variant:COWBOY_HAT":"Brown"}""", Files.readString(file))

        val read = LocalCatalogFiles.readEquips(file)
        assertEquals(mapOf("HAT" to "COWBOY_HAT"), read.bySlot)
        assertEquals(mapOf("COWBOY_HAT" to "Brown"), read.looks)
    }

    // cowboy_hat and cat_tail each exclude the cape slot; red_cape and long_hair exclude nothing.
    // Lazy: JUnit fills the temporary folder in after the constructor has run.
    private val catalog: List<LocalCosmetic> by lazy {
        listOf(Triple("hat", "cowboy_hat", "CAPE"), Triple("back", "cat_tail", "CAPE"), Triple("cape", "red_cape", ""), Triple("head", "long_hair", ""),
            Triple("cape", "duskclient_cape_3", ""), Triple("back", "duskclient_16", ""))
            .map { (slot, key, exclusive) ->
                LocalCosmetic(key, slot, key, dir, emptyList(), emptyList(), LocalRules(exclusiveSlots = exclusive.split(',').filter { it.isNotEmpty() }.toSet()), 0, emptyMap())
            }
    }

    private fun worn(vararg entries: String) = LocalSavedEquips(entries.associate { it.substringBefore('/').uppercase() to it.substringAfter('/') })

    private fun apply(saved: LocalSavedEquips, change: LocalChange) = LocalCatalogFiles.apply(saved, change) { key -> catalog.firstOrNull { it.key == key.lowercase() } }

    @Test
    fun `wearing a cosmetic fills its slot and remembers the look, and taking it off empties the slot`() {
        val wornHat = apply(worn("hat/cowboy_hat"), LocalChange(null, "cowboy_hat", "Brown"))

        assertEquals(mapOf("HAT" to "COWBOY_HAT"), wornHat.bySlot, "keys are stored in upper case, as the old mod wrote them")
        assertEquals(mapOf("COWBOY_HAT" to "Brown"), wornHat.looks)

        val takenOff = apply(wornHat, LocalChange("hat", null))
        assertTrue(takenOff.bySlot.isEmpty())
        assertEquals(mapOf("COWBOY_HAT" to "Brown"), takenOff.looks, "the look is remembered for next time")
    }

    @Test
    fun `whatever cannot be worn with the new cosmetic comes off, whichever of the two says so`() {
        // cat_tail excludes the cape slot: the cape comes off for it
        assertEquals(mapOf("BACK" to "CAT_TAIL"), apply(worn("cape/red_cape"), LocalChange(null, "cat_tail")).bySlot)
        // cowboy_hat excludes the cape slot: worn with one already on, the cape comes off
        assertEquals(mapOf("HAT" to "COWBOY_HAT"), apply(worn("cape/red_cape"), LocalChange(null, "cowboy_hat")).bySlot)
        // long_hair excludes nothing and nothing excludes it: it joins the rest
        assertEquals(
            mapOf("HAT" to "cowboy_hat", "HEAD" to "LONG_HAIR"),
            apply(worn("hat/cowboy_hat"), LocalChange(null, "long_hair")).bySlot,
            "what was already worn is left exactly as it was written",
        )
    }

    @Test
    fun `a cosmetic the catalog does not have changes nothing`() {
        val saved = worn("hat/cowboy_hat")

        assertEquals(saved, apply(saved, LocalChange(null, "missing_hat")))
        assertEquals(LocalSavedEquips(), apply(saved, LocalChange("hat", null)), "taking off by slot needs no cosmetic")
    }

    private fun adapt(json: String, grow: Float = 0f): LocalGeometry.Adapted =
        LocalGeometry.adapt(ByteArrayInputStream(json.toByteArray()).use(BedrockGeometryParser::parse), grow)

    @Test
    fun `body-part bones hang off the player part they name and anything else at the top off the root`() {
        val adapted = adapt(RIG, grow = 0.02f)

        val bones = adapted.geometry.bones
        assertFalse(bones.containsKey("root"), "the file's own root is a container only")
        assertEquals("leftArm", bones.getValue("arm_left").parent)
        assertEquals("head", bones.getValue("head@head").parent, "a bone called head under the player's head is renamed")
        assertEquals("head@head", adapted.names["head"])
        assertEquals("head@head", bones.getValue("brim").parent, "and its children follow the new name")
        assertEquals("helmet@cosmetic", bones.getValue("helmet@cosmetic").name, "a cosmetic bone with a player bone's name is renamed too")
        assertEquals("helmet@cosmetic", bones.getValue("crest").parent)
        assertEquals("root", bones.getValue("aura").parent)
        assertEquals(0.22f, bones.getValue("brim").cubes.single().inflate, 1e-6f, "the slot's inflate is added")
    }

    @Test
    fun `every cube comes out as explicit per-face rectangles on the right geometric faces`() {
        val bones = adapt(RIG).geometry.bones
        val faces = bones.getValue("brim").cubes.single().uv.faces
        val box = bones.getValue("aura").cubes.single().uv.faces

        // the file's east is the model's own right side, which is -X in model space
        assertEquals(2f, faces.getValue(BedrockCubeFace.WEST).uv.x, 1e-6f)
        assertEquals(12f, faces.getValue(BedrockCubeFace.EAST).uv.x, 1e-6f)
        // and its up is the top of the cube, which the engine calls DOWN
        assertEquals(22f, faces.getValue(BedrockCubeFace.DOWN).uv.x, 1e-6f)
        assertEquals(32f, faces.getValue(BedrockCubeFace.UP).uv.x, 1e-6f)
        assertEquals(8f, faces.getValue(BedrockCubeFace.NORTH).size.x, 1e-6f, "a face without a size is as big as the cube's side")

        // a mirrored 8x2x4 box at (0, 0): the side faces trade places and every face reads the other way round
        assertEquals(16f, box.getValue(BedrockCubeFace.WEST).uv.x, 1e-6f)
        assertEquals(-4f, box.getValue(BedrockCubeFace.WEST).size.x, 1e-6f)
        assertEquals(4f, box.getValue(BedrockCubeFace.EAST).uv.x, 1e-6f)
        assertEquals(4f, box.getValue(BedrockCubeFace.UP).uv.y, 1e-6f, "the bottom face's texture runs backwards")
        assertEquals(-4f, box.getValue(BedrockCubeFace.UP).size.y, 1e-6f)
        assertEquals(0.001f, bones.getValue("brim").cubes.single().size.y, 1e-7f, "a flat cube gets a hair of thickness")
        assertNull(bones.getValue("aura").cubes.single().pivot)
    }

    @Test
    fun `a cosmetic bone that mirrors is folded into cubes that say nothing`() {
        val json = """{"format_version":"1.12.0","minecraft:geometry":[{"description":{"texture_width":64,"texture_height":64},"bones":[
            {"name":"left","pivot":[0,0,0],"mirror":true,"cubes":[{"origin":[0,0,0],"size":[1,1,1],"uv":[0,0]},{"origin":[2,0,0],"size":[1,1,1],"uv":[0,0],"mirror":false}]},
            {"name":"right","pivot":[0,0,0],"cubes":[{"origin":[4,0,0],"size":[1,1,1],"uv":[0,0]}]}]}]}"""

        val bones = adapt(json).geometry.bones

        assertTrue(bones.getValue("left").mirror)
        assertEquals(1f, bones.getValue("left").cubes[0].uv.faces.getValue(BedrockCubeFace.EAST).uv.x, 1e-6f, "inherits its bone's mirror")
        assertEquals(2f, bones.getValue("left").cubes[1].uv.faces.getValue(BedrockCubeFace.EAST).uv.x, 1e-6f, "unless it says not to")
        assertEquals(2f, bones.getValue("right").cubes.single().uv.faces.getValue(BedrockCubeFace.EAST).uv.x, 1e-6f)
    }

    @Test
    fun `the service's loadout round-trips what is worn, keeping markers, settings and unowned items out`() {
        val saved = LocalSavedEquips(
            mapOf("dusk:carried" to "true", "HEAD" to "LONG_HAIR", "CAPE" to "DUSKCLIENT_CAPE_3", "BACK" to "DUSKCLIENT_16"),
            mapOf("LONG_HAIR" to "Brown"),
        )
        val base = JsonParser.parseString("""{"cape":9,"accessories":[1],"settings":{"glint":true}}""").asJsonObject

        val loadout = LocalCatalogFiles.toLoadout(saved, base, owned = setOf(3, 16))
        assertEquals(
            JsonParser.parseString("""{"settings":{"glint":true},"cape":3,"accessories":[16],"models":{"HEAD":"LONG_HAIR","variant:LONG_HAIR":"Brown"}}"""),
            loadout,
        )
        assertFalse(LocalCatalogFiles.toLoadout(saved, base, owned = setOf(3)).has("accessories"), "the service refuses what is not owned")

        val back = LocalCatalogFiles.fromLoadout(loadout, LocalSavedEquips(mapOf("dusk:carried" to "true", "HAT" to "COWBOY_HAT")), ::find)
        assertEquals(saved.bySlot.toSortedMap(), back.bySlot.toSortedMap(), "cowboy_hat is not in the loadout, so it comes off")
        assertEquals(saved.looks, back.looks)
    }

    @Test
    fun `a loadout only the launcher wrote leaves the rack's own items on`() {
        val current = worn("head/LONG_HAIR", "cape/DUSKCLIENT_CAPE_3")
        val loadout = JsonParser.parseString("""{"accessories":[16]}""").asJsonObject

        assertEquals(mapOf("HEAD" to "LONG_HAIR", "BACK" to "DUSKCLIENT_16"), LocalCatalogFiles.fromLoadout(loadout, current, ::find).bySlot)
    }

    private fun find(key: String) = catalog.firstOrNull { it.key == key.lowercase() }

    private companion object {
        // a cube on a bone called head, under a root
        val HAT = """{"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":"geometry.hat","texture_width":64,"texture_height":64},"bones":[{"name":"root","pivot":[0,0,0]},{"name":"head","parent":"root","pivot":[0,24,0],"cubes":[{"origin":[-4,24,-4],"size":[8,8,8],"uv":[0,0]}]}]}]}"""

        // a flat brim with per-face UV and a mirrored box around the waist
        const val RIG = """{"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":"geometry.rig","texture_width":64,"texture_height":64},"bones":[
            {"name":"root","pivot":[0,0,0]},
            {"name":"arm_left","parent":"root","pivot":[5,22,0],"cubes":[]},
            {"name":"head","parent":"root","pivot":[0,24,0]},
            {"name":"brim","parent":"head","pivot":[0,24,0],"cubes":[{"origin":[-4,24,-4],"size":[8,0,8],"uv":{"north":{"uv":[0,0]},"east":{"uv":[2,0],"uv_size":[2,2]},"west":{"uv":[12,0],"uv_size":[2,2]},"up":{"uv":[22,0],"uv_size":[2,2]},"down":{"uv":[32,0],"uv_size":[2,2]}},"inflate":0.2}]},
            {"name":"helmet","parent":"head","pivot":[0,24,0],"cubes":[]},
            {"name":"crest","parent":"helmet","pivot":[0,24,0],"cubes":[{"origin":[-1,32,-1],"size":[2,2,2],"uv":[40,0]}]},
            {"name":"aura","parent":"root","pivot":[0,12,0],"cubes":[{"origin":[-4,10,-2],"size":[8,2,4],"uv":[0,0],"mirror":true}]}]}]}"""
    }
}
