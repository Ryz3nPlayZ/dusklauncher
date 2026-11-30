package org.polyfrost.polyplus.test

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.joml.Vector3f
import org.polyfrost.polyplus.client.bedrock.molang.MolangContext
import org.polyfrost.polyplus.client.cosmetics.local.LocalEmoteFiles
import java.nio.file.Files
import java.nio.file.Path

class LocalEmoteFilesTest {
    @TempDir
    lateinit var dir: Path

    private val root: Path by lazy { dir.resolve("catalog") }

    private fun write(path: Path, text: String): Path {
        Files.createDirectories(path.parent)
        Files.writeString(path, text)
        return path
    }

    private fun emote(key: String, animations: String, settings: String? = null, metadata: String? = null, rig: Boolean = true): Path {
        val folder = root.resolve("emotes").resolve("basic").resolve(key)
        if (rig) write(folder.resolve("$key.geometry.steve.json"), RIG)
        write(folder.resolve("$key.animations.json"), animations)
        settings?.let { write(folder.resolve("$key.settings.json"), it) }
        metadata?.let { write(folder.resolve("$key.cosmetic-metadata.json"), it) }
        return folder
    }

    private fun file(clips: String, triggers: String = ""): String =
        """{"format_version":"1.8.0","animations":{$clips}$triggers}"""

    @Test
    fun `an emote plays the clips its trigger names, in that order, and none of the others`() {
        emote(
            "wave",
            file(
                clips = """
                    "animation.wave.start_bkp":{"loop":true,"animation_length":9.0,"bones":{}},
                    "animation.wave.start":{"loop":"hold_on_last_frame","animation_length":1.5,"bones":{"arm_right":{"rotation":[0,0,90]}}},
                    "animation.wave.loop":{"loop":true,"animation_length":2.0,"bones":{}}
                """,
                triggers = ""","triggers":[{"type":"EMOTE","target":"ALL","name":"animation.wave.start","loops":1,"priority":1,"on_complete":{"name":"animation.wave.loop","priority":1}}]""",
            ),
            metadata = """{"display_name":{"en_us":"Wave"},"categories":{"BASIC":20}}""",
        )
        val scan = LocalEmoteFiles.scan(root)

        val emote = scan.emotes.single()
        assertEquals("wave", emote.key)
        assertEquals("Wave", emote.name)
        assertEquals(3, emote.clips.size)
        assertEquals(
            listOf("animation.wave.start" to 1, "animation.wave.loop" to 0),
            emote.steps.map { it.clip to it.loops },
        )
        assertTrue(scan.skipped.isEmpty())
    }

    @Test
    fun `a file with no trigger plays its clips in the file's order`() {
        emote("bow", file(clips = """"animation.bow":{"loop":false,"animation_length":3.0,"bones":{}}"""))
        val emote = LocalEmoteFiles.scan(root).emotes.single()
        assertEquals(listOf("animation.bow" to 0), emote.steps.map { it.clip to it.loops })
        assertNull(emote.category)
        assertEquals("Bow", emote.name)
    }

    @Test
    fun `an emote needs its animation file and its rig`() {
        emote("half", file(clips = """"animation.half":{"loop":true,"bones":{}}"""), rig = false)
        write(root.resolve("emotes").resolve("basic").resolve("rig_only").resolve("rig_only.geometry.steve.json"), RIG)
        val scan = LocalEmoteFiles.scan(root)
        assertTrue(scan.emotes.isEmpty())
        assertEquals(setOf("basic/half", "basic/rig_only"), scan.skipped.keys)
    }

    @Test
    fun `the settings say what ends an emote, how it settles in and how a preview replays it`() {
        val rules = LocalEmoteFiles.readRules(
            write(
                dir.resolve("a.settings.json"),
                """[{"type":"INTERRUPTS_EMOTE","id":"UNUSED","enabled":true,"data":{"MOVEMENT":true,"MOVEMENT_ACTIVE_AFTER":0.5}},
                    {"type":"TRANSITION_DELAY","id":"WAVE","enabled":true,"data":{"time":150}},
                    {"type":"PREVIEW_RESET_TIME","id":"WAVE","enabled":true,"data":{"time":8.0}}]""",
            ),
        )
        assertTrue(rules.interruptsOnMovement)
        assertFalse(rules.allowSwinging)
        assertEquals(150, rules.transitionMs)
        assertEquals(8.0f, rules.previewResetSeconds)

        // an emote to walk through names nothing that ends it
        val movement = LocalEmoteFiles.readRules(
            write(dir.resolve("b.settings.json"), """[{"type":"INTERRUPTS_EMOTE","id":"X","enabled":true,"data":{}}]"""),
        )
        assertFalse(movement.interruptsOnMovement)
        // a swing of the arm still ends it: only a rule that says so opts out
        assertFalse(movement.allowSwinging)
        assertNull(movement.transitionMs)
        assertNull(movement.previewResetSeconds)

        // a reset time in hours is a way of saying a preview never restarts it, and so is a late cutoff
        val never = LocalEmoteFiles.readRules(
            write(
                dir.resolve("c.settings.json"),
                """[{"type":"INTERRUPTS_EMOTE","id":"X","enabled":true,"data":{"MOVEMENT":true,"MOVEMENT_ACTIVE_AFTER":1800.0}},
                    {"type":"PREVIEW_RESET_TIME","id":"X","enabled":true,"data":{"time":10000000000.0}}]""",
            ),
        )
        assertFalse(never.interruptsOnMovement)
        assertNull(never.previewResetSeconds)

        val gesture = LocalEmoteFiles.readRules(
            write(dir.resolve("d.settings.json"), """[{"type":"INTERRUPTS_EMOTE","id":"X","enabled":true,"data":{"ARM_SWING":false,"ATTACK":false}}]"""),
        )
        assertTrue(gesture.allowSwinging)
        assertFalse(gesture.interruptsOnMovement)
    }

    @Test
    fun `an emote is listed under the category its metadata ranks first`() {
        write(root.resolve("configuration").resolve("categories").resolve("dance.category-metadata.json"), """{"id":"DANCE","display_name":{"en_us":"Dances"},"order":1}""")
        write(root.resolve("configuration").resolve("categories").resolve("basic.category-metadata.json"), """{"id":"BASIC","display_name":{"en_us":"Simple"},"order":4}""")
        emote(
            "groove",
            file(clips = """"animation.groove":{"loop":true,"bones":{}}"""),
            metadata = """{"display_name":{"en_us":"Groove"},"categories":{"BASIC":20,"DANCE":5}}""",
        )
        val category = LocalEmoteFiles.scan(root).emotes.single().category
        assertEquals("Dances", category?.label)
        assertEquals(1.0, category?.order)
    }

    @Test
    fun `a clip written as compound molang is read like any other`() {
        // necromancy_powers' skulls and spider_crawl's arms, as their files have them
        emote(
            "powers",
            file(
                clips = """
                    "animation.powers.start":{"loop":false,"animation_length":9.0,"bones":{"skulls":{"rotation":{"3.8333":[0.0,"({({variable.random_rot=math.random(0.0,360.0)});})",0.0],"8.0":{"pre":[0.0,"({({variable.random_rot=math.random(0.0,360.0)});})",0.0],"post":0.0}}}}},
                    "animation.powers.loop":{"loop":true,"animation_length":2.0,"bones":{"arm_left":{"rotation":{"0.0":["({((query.modified_distance_moved>variable.last_modified_distance_moved)?({({variable.last_moved_time=query.anim_time});}):0.0);({variable.last_modified_distance_moved=query.modified_distance_moved});({return ((math.sin((query.modified_distance_moved*20.0))*45.0)*math.clamp((1.0-(query.anim_time-variable.last_moved_time)),0.0,1.0))});})",7.49282,0.32902]}}}}
                """,
                triggers = ""","triggers":[{"type":"EMOTE","target":"ALL","name":"animation.powers.start","loops":1,"on_complete":{"name":"animation.powers.loop"}}]""",
            ),
        )
        val emote = LocalEmoteFiles.scan(root).emotes.single()
        assertEquals(2, emote.clips.size)
        assertEquals(listOf("animation.powers.start" to 1, "animation.powers.loop" to 0), emote.steps.map { it.clip to it.loops })
        val skulls = emote.clips.getValue("animation.powers.start").boneAnimations.getValue("skulls").rotation
        assertEquals(160f, skulls.maxTimeTicks, 1e-3f)
        val turned = skulls.sample(76.666f, MolangContext.forAnimation(3.8333f), Vector3f()) { _, from, to, _, alpha, _ -> Vector3f(from).lerp(to, alpha) }
        assertTrue(turned.x == 0f && turned.y >= 0f && turned.y <= Math.PI.toFloat() * 2f && turned.z == 0f, "skulls turned to $turned")
    }

    @Test
    fun `an emote keeps the id it was given when more of them arrive`() {
        val ledger = dir.resolve("ledger.json")
        val first = LocalEmoteFiles.assignIds(ledger, listOf("wave_r", "wave"), 1_100_000)
        assertEquals(mapOf("wave_r" to 1_100_001, "wave" to 1_100_000), first)

        val later = LocalEmoteFiles.assignIds(ledger, listOf("applaud", "wave_r", "wave"), 1_100_000)
        assertEquals(first["wave"], later["wave"])
        assertEquals(first["wave_r"], later["wave_r"])
        assertEquals(1_100_002, later["applaud"])
    }

    private companion object {
        val RIG = """{"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":"geometry.steve","texture_width":64,"texture_height":64},"bones":[{"name":"root"},{"name":"head","parent":"root","pivot":[0,24,0]}]}]}"""
    }
}
