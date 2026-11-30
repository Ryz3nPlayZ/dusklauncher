package org.polyfrost.polyplus.test

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.joml.Quaternionf
import org.joml.Vector3f
import org.polyfrost.polyplus.client.bedrock.animation.BedrockAnimation
import org.polyfrost.polyplus.client.bedrock.animation.BedrockAnimationParser
import org.polyfrost.polyplus.client.bedrock.animation.LoopMode
import org.polyfrost.polyplus.client.bedrock.geometry.BedrockGeometryParser
import org.polyfrost.polyplus.client.bedrock.geometry.PlayerModelBone
import org.polyfrost.polyplus.client.cosmetics.local.LocalGeometry
import org.polyfrost.polyplus.client.emotes.rig.EmoteRig
import java.io.ByteArrayInputStream
import kotlin.math.abs

class EmoteRigTest {
    private val variables = mutableMapOf<String, Float>()

    private fun rig(json: String): EmoteRig = EmoteRig.of(BedrockGeometryParser.parse(ByteArrayInputStream(json.toByteArray()))) { name ->
        LocalGeometry.PART_BY_NAME[name]?.let(PlayerModelBone::fromBedrockNameOrNull) ?: PlayerModelBone.fromBedrockNameOrNull(name)
    }

    private fun animation(clips: String): BedrockAnimation =
        BedrockAnimationParser.parseStream(ByteArrayInputStream("""{"format_version":"1.8.0","animations":{$clips}}""".toByteArray()))
            .animations.values.first()

    private fun animated(bones: String): BedrockAnimation =
        animation(""""animation.test.a":{"loop":true,"animation_length":1.0,"bones":{$bones}}""")

    private val still = BedrockAnimation("still", 20f, LoopMode.LOOP, boneAnimations = emptyMap())
    private val standing = Vector3f()
    private val unscaled = Vector3f(1f, 1f, 1f)

    private fun near(expected: Vector3f, actual: Vector3f, what: String, tolerance: Float = 1e-4f) {
        assertTrue(
            abs(expected.x - actual.x) < tolerance && abs(expected.y - actual.y) < tolerance && abs(expected.z - actual.z) < tolerance,
            "$what: expected $expected, got $actual",
        )
    }

    @Test
    fun `every body part is standing when nothing moves`() {
        val pose = rig(RIG).pose(still, 0f, null, variables)
        assertEquals(listOf("head", "body", "rightArm", "leftArm", "rightLeg", "leftLeg"), pose.keys.toList())
        for ((part, transform) in pose) {
            near(standing, transform.position, "$part position")
            near(standing, transform.rotation, "$part rotation")
            near(unscaled, transform.scale, "$part scale")
        }
    }

    @Test
    fun `a bone's turn carries the parts under it, each about the bone it turns`() {
        val pose = rig(RIG).pose(animated(""""body_orbit":{"rotation":[90,0,0]},"arm_left":{"rotation":[0,0,90]}"""), 0f, null, variables)

        // the whole trunk has swung a quarter turn about a point above the waist
        for (part in listOf("body", "head")) {
            near(Vector3f(0f, -6f, -6f), pose.getValue(part).position, "$part position")
            near(Vector3f(QUARTER_TURN, 0f, 0f), pose.getValue(part).rotation, "$part rotation")
        }
        // the arm hangs 4 units below where the trunk turns, and has swung out about its own shoulder as well
        near(Vector3f(0f, -4f, -4f), pose.getValue("leftArm").position, "leftArm position")
        val expected = Quaternionf().rotationX(QUARTER_TURN).mul(Quaternionf().rotationZ(QUARTER_TURN))
        pose.getValue("leftArm").rotation.let { Quaternionf().rotationZYX(it.z, it.y, it.x) }
            .let { actual -> assertTrue(Quaternionf(expected).mul(actual.invert()).angle() < 1e-3f, "arm turned to $actual from $expected") }
        for (part in listOf("rightArm", "rightLeg", "leftLeg")) {
            near(standing, pose.getValue(part).position, "$part position")
            near(standing, pose.getValue(part).rotation, "$part rotation")
        }
    }

    @Test
    fun `a keyframed turn is sampled between its keys`() {
        val pose = rig(RIG).pose(animated(""""body_orbit":{"rotation":{"0.0":[0,0,0],"1.0":[90,0,0]}}"""), 10f, null, variables)
        near(Vector3f(QUARTER_TURN / 2f, 0f, 0f), pose.getValue("head").rotation, "head rotation")
    }

    @Test
    fun `a bone's scale reaches its part axis by axis`() {
        val pose = rig(RIG).pose(animated(""""arm_left":{"scale":[2,1,0.5]}"""), 0f, null, variables)
        near(Vector3f(2f, 1f, 0.5f), pose.getValue("leftArm").scale, "leftArm scale")
        near(unscaled, pose.getValue("head").scale, "head scale")
    }

    @Test
    fun `a part whose rig bone turns about another point lands where that point sends it`() {
        // the body bone sits at the waist; turned a quarter turn there, the top of the trunk goes out level with it
        val atWaist = RIG.replace("\"name\":\"body\",\"parent\":\"body_orbit\",\"pivot\":[0,24,0]", "\"name\":\"body\",\"parent\":\"body_orbit\",\"pivot\":[0,12,0]")
        val pose = rig(atWaist).pose(animated(""""body":{"rotation":[90,0,0]}"""), 0f, null, variables)
        near(Vector3f(0f, -12f, -12f), pose.getValue("body").position, "body position")
        near(Vector3f(QUARTER_TURN, 0f, 0f), pose.getValue("body").rotation, "body rotation")
    }

    @Test
    fun `a bone that is its own parent, or in a cycle, is a root`() {
        val cyclic = rig(
            """{"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":"geometry.test","texture_width":64,"texture_height":64},"bones":[""" +
                """{"name":"a","parent":"b"},{"name":"b","parent":"a"},{"name":"head","parent":"a","pivot":[0,24,0]}]}]}""",
        )
        assertEquals(3, cyclic.boneCount)
        near(standing, cyclic.pose(still, 0f, null, variables).getValue("head").position, "head position")
    }

    @Test
    fun `a chain under a bone flattened to nothing stays finite`() {
        // how some clips hide a bone: scale 0
        val pose = rig(RIG).pose(animated(""""body_orbit":{"scale":0}"""), 0f, null, variables)
        for ((part, transform) in pose) {
            val values = with(transform) { listOf(position.x, position.y, position.z, rotation.x, rotation.y, rotation.z, scale.x, scale.y, scale.z) }
            assertTrue(values.all { it.isFinite() }, "$part: $transform")
            // the parts the rig has bones for vanish with it; a part it has no bone for is left standing
            val flattened = part in listOf("head", "body", "leftArm")
            val wanted = if (flattened) 0f else 1f
            near(Vector3f(wanted, wanted, wanted), transform.scale, "$part scale", 1e-6f)
        }
    }

    @Test
    fun `a part turned to exactly a quarter pitch keeps its other turns`() {
        // at a Y turn of exactly 90 degrees the other two angles are tangled; this must still come out as the same turn
        val turn = Quaternionf().rotationX(QUARTER_TURN).mul(Quaternionf().rotationZ(QUARTER_TURN))
        val pose = rig(RIG).pose(animated(""""body_orbit":{"rotation":[90,0,0]},"arm_left":{"rotation":[0,0,90]}"""), 0f, null, variables)
        pose.getValue("leftArm").rotation.let { angles ->
            assertTrue(angles.y.isFinite(), "angles $angles")
            assertTrue(Quaternionf(turn).mul(Quaternionf().rotationZYX(angles.z, angles.y, angles.x).invert()).angle() < 1e-3f, "angles $angles")
        }
    }

    private companion object {
        const val QUARTER_TURN = Math.PI.toFloat() / 2f

        val RIG = """
            {"format_version":"1.12.0","minecraft:geometry":[{"description":{"identifier":"geometry.test","texture_width":64,"texture_height":64},"bones":[
             {"name":"root"},
             {"name":"body_orbit","parent":"root","pivot":[0,18,0]},
             {"name":"body","parent":"body_orbit","pivot":[0,24,0]},
             {"name":"head","parent":"body","pivot":[0,24,0]},
             {"name":"arms","parent":"body","pivot":[0,22,0]},
             {"name":"arm_left","parent":"arms","pivot":[5,22,0]}
            ]}]}
        """.trimIndent()
    }
}
