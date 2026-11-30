package org.polyfrost.polyplus.client.cosmetics.local

import org.joml.Vector2f
import org.joml.Vector3f
import org.polyfrost.polyplus.client.bedrock.geometry.BedrockBone
import org.polyfrost.polyplus.client.bedrock.geometry.BedrockCube
import org.polyfrost.polyplus.client.bedrock.geometry.BedrockCubeFace
import org.polyfrost.polyplus.client.bedrock.geometry.BedrockCubeUv
import org.polyfrost.polyplus.client.bedrock.geometry.BedrockFaceUv
import org.polyfrost.polyplus.client.bedrock.geometry.BedrockGeometry
import org.polyfrost.polyplus.client.bedrock.geometry.BedrockGeometryDescription

/**
 * Rewrites a geometry from the local catalog into the conventions the Bedrock
 * engine expects, so that the engine draws what the catalog means. Measured
 * against the catalog's reference table; see essentialcosmetic's tools/fork-eq.
 * <p>
 * Local catalogs differ from the engine's own assets in four ways, all removed here on the data side:
 * <ul>
 * <li>Every cube becomes per-face UV with explicit rectangles. Box layout, a mirror that
 * trades the two side faces, and a bottom face whose V runs backwards are all resolved.</li>
 * <li>Rectangles are handed over by geometric face: the catalog's `east`/`west` and
 * `up`/`down` name the opposite faces from the engine's.</li>
 * <li>Body-part bones (`head`, `arm_left`, ...) hang off the player part they name, so
 * they take its live pose. Anything else at the top hangs off the player's root.</li>
 * <li>The slot's inflate is added to every cube, and a flat cube gets a hair of
 * thickness so that inflate reaches it too.</li>
 * </ul>
 */
internal object LocalGeometry {
    class Adapted(val geometry: BedrockGeometry, val names: Map<String, String>)

    /** bone names the engine treats as parts of the player */
    val PLAYER_NAMES = setOf("root", "head", "helmet", "body", "rightArm", "leftArm", "rightLeg", "leftLeg")

    /** a body-part bone as the catalog spells it -> the player bone it follows */
    val PART_BY_NAME: Map<String, String> = mapOf(
        "head" to "head", "__head__" to "head",
        "body" to "body", "__body__" to "body",
        "arm_left" to "leftArm", "left_arm" to "leftArm", "leftArm" to "leftArm", "__arm_left__" to "leftArm",
        "arm_right" to "rightArm", "right_arm" to "rightArm", "rightArm" to "rightArm", "__arm_right__" to "rightArm",
        "leg_left" to "leftLeg", "left_leg" to "leftLeg", "leftLeg" to "leftLeg", "__leg_left__" to "leftLeg",
        "leg_right" to "rightLeg", "leg_right" to "rightLeg", "rightLeg" to "rightLeg", "__leg_right__" to "rightLeg",
    )

    private const val HAIR = 0.001f

    /** what the engine is told the player skeleton is; bone positions come out relative to these pivots */
    val PLAYER: BedrockGeometry = run {
        val pivots = linkedMapOf(
            "root" to floatArrayOf(0f, 0f, 0f),
            "head" to floatArrayOf(0f, 24f, 0f),
            "body" to floatArrayOf(0f, 24f, 0f),
            "rightArm" to floatArrayOf(-5f, 22f, 0f),
            "leftArm" to floatArrayOf(5f, 22f, 0f),
            "rightLeg" to floatArrayOf(-1.9f, 12f, 0f),
            "leftLeg" to floatArrayOf(1.9f, 12f, 0f),
        )
        val bones = pivots.mapValues { (name, pivot) ->
            BedrockBone(name, "", Vector3f(pivot[0], pivot[1], pivot[2]), Vector3f(), emptyList(), -1)
        }
        BedrockGeometry(BedrockGeometryDescription("geometry.local_player", 64, 64), bones)
    }

    /**
     * @param grow inflate added to every cube, on top of its own
     * @return the geometry to build the model from, and every bone's new name
     */
    fun adapt(geo: BedrockGeometry, grow: Float): Adapted {
        val outName = LinkedHashMap<String, String>()   // catalog bone -> engine bone; absent = dropped
        for (bone in geo.bones.values) {
            val part = PART_BY_NAME[bone.name]
            val top = bone.parent.isEmpty()
            outName[bone.name] = when {
                top && part == null && bone.name in PLAYER_NAMES && bone.cubes.isEmpty() -> continue   // the file's own "root": a container only
                top && part == null && bone.name in PLAYER_NAMES -> bone.name + "_top"                 // keeps cubes, frees the engine's name
                // the engine walks "children of head" without stopping when a cosmetic bone called "head"
                // hangs off the player's "head"
                bone.name == part -> bone.name + "@" + part
                // children of a cosmetic bone called "helmet" would be taken for separate attachments
                part == null && bone.name in PLAYER_NAMES -> bone.name + "@cosmetic"
                else -> bone.name
            }
        }

        val names = LinkedHashMap<String, String>()
        val out = LinkedHashMap<String, BedrockBone>()
        for (bone in geo.bones.values) {
            val name = outName[bone.name] ?: continue
            val part = PART_BY_NAME[bone.name]
            val parent = if (part != null) {
                part                                           // follows the player's live pose
            } else {
                var above = bone.parent
                var steps = 0
                while (!above.isEmpty() && above !in outName && steps++ < geo.bones.size) above = geo.bones[above]?.parent ?: ""
                if (above.isEmpty() || above !in outName) "root" else outName.getValue(above)
            }
            val cubes = bone.cubes.map { cube(it, grow) }
            out[name] = BedrockBone(name, parent, bone.pivot, bone.rotation, cubes, -1, bone.mirror)
            names[bone.name] = name
        }
        val description = BedrockGeometryDescription("geometry.local", geo.description.textureWidth, geo.description.textureHeight)
        return Adapted(BedrockGeometry(description, out), names)
    }

    private fun extent(size: Float) = if (size == 0f) HAIR else Math.abs(size)

    private fun cube(c: BedrockCube, grow: Float): BedrockCube {
        val faces = LinkedHashMap<BedrockCubeFace, BedrockFaceUv>()
        for ((face, r) in rects(c)) {
            faces[face] = BedrockFaceUv(Vector2f(r[0], r[1]), Vector2f(r[2] - r[0], r[3] - r[1]))
        }
        return BedrockCube(
            c.origin,
            Vector3f(extent(c.size.x), extent(c.size.y), extent(c.size.z)),
            BedrockCubeUv(emptyList(), faces),
            c.inflate + grow,
            null,
            Vector3f(),
            false,
        )
    }

    /**
     * engine face -> {u0, v0, u1, v1} in texels. v0 above v1 means the texture runs backwards there.
     * The engine's face names are its geometric faces: DOWN is the top of a cube, UP the bottom.
     */
    private fun rects(c: BedrockCube): Map<BedrockCubeFace, FloatArray> {
        val out = LinkedHashMap<BedrockCubeFace, FloatArray>()
        if (c.uv.faces.isNotEmpty()) {
            for ((fileFace, uv) in c.uv.faces) {
                val face = when (fileFace) {
                    // the catalog names the sides from the model's own point of view
                    BedrockCubeFace.EAST -> BedrockCubeFace.WEST
                    BedrockCubeFace.WEST -> BedrockCubeFace.EAST
                    // and counts Y upwards
                    BedrockCubeFace.UP -> BedrockCubeFace.DOWN
                    BedrockCubeFace.DOWN -> BedrockCubeFace.UP
                    else -> fileFace
                }
                val size = if (uv.size.x == 0f && uv.size.y == 0f) faceSize(face, c.size) else uv.size
                var u0 = uv.uv.x
                var u1 = u0 + size.x
                val v0 = uv.uv.y
                val v1 = v0 + size.y
                if (c.mirror) {                               // a mirrored texture reads the other way round
                    val t = u0
                    u0 = u1
                    u1 = t
                }
                out[face] = floatArrayOf(u0, v0, u1, v1)
            }
            return out
        }

        val box = c.uv.box
        val u = (if (box.size >= 2) box[0] else 0).toFloat()
        val v = (if (box.size >= 2) box[1] else 0).toFloat()
        val dx = Math.abs(c.size.x)
        val dy = Math.abs(c.size.y)
        val dz = Math.abs(c.size.z)
        out[BedrockCubeFace.DOWN] = floatArrayOf(u + dz, v, u + dz + dx, v + dz)                  // top
        out[BedrockCubeFace.UP] = floatArrayOf(u + dz + dx, v + dz, u + dz + dx + dx, v)          // bottom, V runs backwards
        out[BedrockCubeFace.WEST] = floatArrayOf(u, v + dz, u + dz, v + dz + dy)
        out[BedrockCubeFace.NORTH] = floatArrayOf(u + dz, v + dz, u + dz + dx, v + dz + dy)
        out[BedrockCubeFace.EAST] = floatArrayOf(u + dz + dx, v + dz, u + dz + dx + dz, v + dz + dy)
        out[BedrockCubeFace.SOUTH] = floatArrayOf(u + dz + dx + dz, v + dz, u + dz + dx + dz + dx, v + dz + dy)
        if (c.mirror) {                                         // the two side faces trade places and every face flips
            val west = out.getValue(BedrockCubeFace.WEST)
            out[BedrockCubeFace.WEST] = out.getValue(BedrockCubeFace.EAST)
            out[BedrockCubeFace.EAST] = west
            for (r in out.values) {
                val t = r[0]
                r[0] = r[2]
                r[2] = t
            }
        }
        return out
    }

    private fun faceSize(face: BedrockCubeFace, size: Vector3f): Vector2f = when (face) {
        BedrockCubeFace.UP, BedrockCubeFace.DOWN -> Vector2f(Math.abs(size.x), Math.abs(size.z))
        BedrockCubeFace.EAST, BedrockCubeFace.WEST -> Vector2f(Math.abs(size.z), Math.abs(size.y))
        else -> Vector2f(Math.abs(size.x), Math.abs(size.y))
    }
}
