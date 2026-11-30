package org.polyfrost.polyplus.client.cosmetics.local

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import net.minecraft.resources.Identifier
import org.apache.logging.log4j.LogManager
import org.joml.Vector3f
import org.polyfrost.polyplus.PolyPlusConstants
import org.polyfrost.polyplus.client.bedrock.geometry.BedrockBone
import org.polyfrost.polyplus.client.bedrock.geometry.BedrockGeometry
import org.polyfrost.polyplus.client.bedrock.geometry.BedrockGeometryDescription
import org.polyfrost.polyplus.client.bedrock.model.BedrockEffectModel
import org.polyfrost.polyplus.client.bedrock.render.BedrockMeshVertex
import org.polyfrost.polyplus.client.bedrock.render.BedrockQuad
import org.polyfrost.polyplus.client.cosmetics.assets.RemoteTextures
import org.polyfrost.polyplus.client.cosmetics.runtime.AttachedCosmetic
import org.polyfrost.polyplus.client.network.http.responses.BodySlot
import java.io.File
import java.nio.file.Files
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * DuskClient's bundled accessories (`assets/duskclient/cosmetics/registry.json`), worn and drawn
 * by this engine like any local cosmetic. They are Java block models, so they are baked into quads
 * exactly the way DuskClient's AccessoriesLayer draws them, and hung off the player part they name.
 * Nothing here needs DuskClient running: its assets are read off the shared classpath, and when they
 * are not there this finds nothing.
 */
internal object DuskAccessories {
    private const val ROOT = "/assets/duskclient/cosmetics/"
    private const val KEY_PREFIX = "duskclient_"
    private const val CACHE = "dusk/cache/duskclient-accessories"

    private val LOGGER = LogManager.getLogger("dusk/duskaccessories")

    private class Entry(
        val id: Int,
        val attachment: String,
        val offset: FloatArray,
        val mirrored: Boolean,
        val frames: Int,
        val ticksPerFrame: Int,
    )

    @Volatile
    private var entries: Map<String, Entry> = emptyMap()

    fun owns(cosmetic: LocalCosmetic): Boolean = cosmetic.key in entries

    /** what the registry lists, as local cosmetics with ids counted up from the two given */
    fun scan(firstGroupId: Int, firstDefinitionId: Int): List<LocalCosmetic> {
        val registry = resource("registry.json") ?: return emptyList()
        val accessories = runCatching { JsonParser.parseString(String(registry)).asJsonObject.getAsJsonArray("accessories") }
            .getOrNull() ?: return emptyList()
        val cache = File(CACHE).toPath()
        val out = ArrayList<LocalCosmetic>()
        val found = LinkedHashMap<String, Entry>()
        var groupId = firstGroupId
        var definitionId = firstDefinitionId
        for (element in accessories) {
            try {
                val o = element.asJsonObject
                val id = o.get("id").asInt
                val png = resource("accessories/$id/texture.png") ?: continue
                if (resource("accessories/$id/model.json") == null) continue
                val texture = cache.resolve("$id.png")
                Files.createDirectories(cache)
                Files.write(texture, png)
                val attachment = o.get("attachment")?.asString ?: "body"
                val name = o.get("name")?.asString ?: "Accessory $id"
                val key = "$KEY_PREFIX$id"
                found[key] = Entry(
                    id,
                    attachment,
                    floats(o.getAsJsonArray("offset")),
                    o.get("mirrored")?.asBoolean ?: false,
                    maxOf(1, o.get("frames")?.asInt ?: 1),
                    maxOf(1, o.get("ticksPerFrame")?.asInt ?: 1),
                )
                val models = listOf(LocalCatalogFiles.WIDE, LocalCatalogFiles.SLIM)
                val definitions = mapOf(name to models.associateWith { definitionId++ })
                out += LocalCosmetic(
                    key = key,
                    slotKey = slotKey(attachment, name, o.get("flags")?.asInt ?: 0),
                    name = name,
                    folder = cache,
                    looks = listOf(LocalLook(name, texture)),
                    models = models,
                    rules = LocalRules(),
                    groupId = groupId++,
                    definitions = definitions,
                )
            } catch (e: Exception) {
                LOGGER.warn("DuskClient accessory {} could not be read", element, e)
            }
        }
        entries = found
        return out
    }

    /** the rack slot an accessory goes in: by the part it hangs off, and for the body by what it is */
    private fun slotKey(attachment: String, name: String, flags: Int): String {
        val n = name.lowercase()
        return when (attachment) {
            "head" -> "hat"
            "left_arm", "right_arm" -> "arms"
            "left_leg", "right_leg" -> "shoes"
            else -> when {
                flags and 0x40 != 0 -> "pet"                                    // sits where a parrot would
                "katana" in n || "sword" in n -> "back"
                else -> "accessory"
            }
        }
    }

    fun load(id: Int, cosmetic: LocalCosmetic, look: LocalLook, slot: BodySlot, slim: Boolean): AttachedCosmetic? {
        val entry = entries[cosmetic.key] ?: return null
        val json = resource("accessories/${entry.id}/model.json") ?: return null
        if (!Files.isRegularFile(look.texture)) return null

        // which player part, and DuskClient's per-part shift (pixels); mirrored swaps left and right
        var dx = 0f
        val dy: Float
        val part: String
        when (entry.attachment) {
            "head" -> { part = "head"; dy = 4f }
            "left_arm" -> { part = if (entry.mirrored) "rightArm" else "leftArm"; dx = -1f + if (slim) 0.5f else 0f; dy = -6f }
            "right_arm" -> { part = if (entry.mirrored) "leftArm" else "rightArm"; dx = 1f - if (slim) 0.5f else 0f; dy = -6f }
            "left_leg" -> { part = if (entry.mirrored) "rightLeg" else "leftLeg"; dy = -8f }
            "right_leg" -> { part = if (entry.mirrored) "leftLeg" else "rightLeg"; dy = -8f }
            else -> { part = "body"; dy = -8f }
        }
        val shift = Vector3f((entry.offset[0] + dx) / 16f - 0.5f, (entry.offset[1] + dy) / 16f + 0.25f - 0.5f, entry.offset[2] / 16f - 0.5f)
        val quads = bake(json, shift, entry.mirrored)
        if (quads.isEmpty()) return null

        val pivot = LocalGeometry.PLAYER.bones.getValue(part).pivot
        val boneName = "duskclient_${entry.id}"
        val geometry = BedrockGeometry(
            BedrockGeometryDescription("geometry.duskclient_${entry.id}", 16, 16),
            mapOf(boneName to BedrockBone(boneName, part, Vector3f(pivot), Vector3f(), emptyList(), baked = quads)),
        )
        val model = BedrockEffectModel.build(geometry, LocalGeometry.PLAYER)
        LOGGER.info("DuskClient accessory loaded: {} on {} ({}): {} quad(s)", cosmetic.name, part, if (slim) "slim" else "wide", quads.size)
        return AttachedCosmetic(
            id = Identifier.fromNamespaceAndPath(PolyPlusConstants.ID, "local/$id/attached"),
            slot = slot,
            texture = RemoteTextures.register(Identifier.fromNamespaceAndPath(PolyPlusConstants.ID, "local/$id/texture"), look.texture),
            model = model,
            textureFrameCount = entry.frames,
            frameTicks = entry.ticksPerFrame.toFloat(),
            localKey = cosmetic.key,
        )
    }

    /**
     * The block model's faces as Cosmetica bakes them (DuskClient's AccessoryModel), then carried
     * into the part's own space: DuskClient draws them under scale(1,-1,-1), an optional
     * scale(-1,1,1), a half turn about Y and [shift], which together come to the flips below.
     * Out come pixels, as the engine counts them.
     */
    private fun bake(json: ByteArray, shift: Vector3f, mirrored: Boolean): List<BedrockQuad> {
        val root = JsonParser.parseString(String(json)).asJsonObject
        val elements = root.getAsJsonArray("elements") ?: return emptyList()
        val sx = if (mirrored) 1f else -1f
        val out = ArrayList<BedrockQuad>()
        for (e in elements) {
            val el = e.asJsonObject
            val from = vec(el.getAsJsonArray("from"))
            val to = vec(el.getAsJsonArray("to"))
            var rx = 0f
            var ry = 0f
            var rz = 0f
            var origin = Vector3f()
            el.getAsJsonObject("rotation")?.let { r ->
                r.getAsJsonArray("origin")?.let { origin = vec(it) }
                if (r.has("angle")) {
                    val a = r.get("angle").asFloat
                    when (r.get("axis")?.asString ?: "y") {
                        "x" -> rx = a
                        "z" -> rz = a
                        else -> ry = a
                    }
                } else {
                    rx = r.get("x")?.asFloat ?: 0f
                    ry = r.get("y")?.asFloat ?: 0f
                    rz = r.get("z")?.asFloat ?: 0f
                }
            }
            val faces = el.getAsJsonObject("faces") ?: JsonObject()
            for (face in Face.entries) {
                val f = faces.getAsJsonObject(face.key) ?: continue
                val uv = f.getAsJsonArray("uv")?.let(::floats) ?: defaultUv(face, from, to)
                val quadrant = ((f.get("rotation")?.asInt ?: 0) / 90) and 3
                val verts = Array(4) { i ->
                    val c = rotate(face.corner(i, from, to), origin, rx, ry, rz)
                    // block units, then DuskClient's placement, then pixels in the part's space
                    val lx = c.x / 16f + shift.x
                    val ly = c.y / 16f + shift.y
                    val lz = c.z / 16f + shift.z
                    BedrockMeshVertex(sx * lx * 16f, -ly * 16f, lz * 16f, u(uv, i + quadrant) / 16f, v(uv, i + quadrant) / 16f)
                }
                // a mirror turns the winding inside out; keep the faces facing out
                val ordered = if (mirrored) arrayOf(verts[3], verts[2], verts[1], verts[0]) else verts
                val (nx, ny, nz) = normal(ordered)
                out += BedrockQuad(ordered[0], ordered[1], ordered[2], ordered[3], nx, ny, nz)
            }
        }
        return out
    }

    private enum class Face(val key: String, val order: Array<IntArray>) {
        DOWN("down", arrayOf(intArrayOf(0, 0, 1), intArrayOf(0, 0, 0), intArrayOf(1, 0, 0), intArrayOf(1, 0, 1))),
        UP("up", arrayOf(intArrayOf(0, 1, 0), intArrayOf(0, 1, 1), intArrayOf(1, 1, 1), intArrayOf(1, 1, 0))),
        NORTH("north", arrayOf(intArrayOf(1, 1, 0), intArrayOf(1, 0, 0), intArrayOf(0, 0, 0), intArrayOf(0, 1, 0))),
        SOUTH("south", arrayOf(intArrayOf(0, 1, 1), intArrayOf(0, 0, 1), intArrayOf(1, 0, 1), intArrayOf(1, 1, 1))),
        WEST("west", arrayOf(intArrayOf(0, 1, 0), intArrayOf(0, 0, 0), intArrayOf(0, 0, 1), intArrayOf(0, 1, 1))),
        EAST("east", arrayOf(intArrayOf(1, 1, 1), intArrayOf(1, 0, 1), intArrayOf(1, 0, 0), intArrayOf(1, 1, 0)));

        fun corner(i: Int, from: Vector3f, to: Vector3f): Vector3f {
            val o = order[i]
            return Vector3f(if (o[0] == 0) from.x else to.x, if (o[1] == 0) from.y else to.y, if (o[2] == 0) from.z else to.z)
        }
    }

    // BlockFaceUV: index 0 (u0,v0), 1 (u0,v1), 2 (u1,v1), 3 (u1,v0)
    private fun u(uv: FloatArray, index: Int) = if (index % 4 > 1) uv[2] else uv[0]

    private fun v(uv: FloatArray, index: Int): Float {
        val i = index % 4
        return if (i in 1..2) uv[3] else uv[1]
    }

    private fun defaultUv(face: Face, from: Vector3f, to: Vector3f): FloatArray = when (face) {
        Face.DOWN, Face.UP -> floatArrayOf(from.x, from.z, to.x, to.z)
        Face.NORTH, Face.SOUTH -> floatArrayOf(from.x, 16 - to.y, to.x, 16 - from.y)
        Face.WEST, Face.EAST -> floatArrayOf(from.z, 16 - to.y, to.z, 16 - from.y)
    }

    private fun rotate(p: Vector3f, o: Vector3f, rx: Float, ry: Float, rz: Float): Vector3f {
        var c = p
        if (rx != 0f) rot(c.y, c.z, o.y, o.z, rx).let { c = Vector3f(c.x, it[0], it[1]) }
        if (ry != 0f) rot(c.x, c.z, o.x, o.z, -ry).let { c = Vector3f(it[0], c.y, it[1]) }
        if (rz != 0f) rot(c.x, c.y, o.x, o.y, rz).let { c = Vector3f(it[0], it[1], c.z) }
        return c
    }

    private fun rot(p0: Float, p1: Float, o0: Float, o1: Float, deg: Float): FloatArray {
        val a = Math.toRadians(deg.toDouble())
        val s = sin(a).toFloat()
        val co = cos(a).toFloat()
        val a0 = p0 - o0
        val a1 = p1 - o1
        return floatArrayOf(a0 * co - a1 * s + o0, a0 * s + a1 * co + o1)
    }

    private fun normal(v: Array<BedrockMeshVertex>): Triple<Float, Float, Float> {
        val ax = v[1].x - v[0].x; val ay = v[1].y - v[0].y; val az = v[1].z - v[0].z
        val bx = v[2].x - v[0].x; val by = v[2].y - v[0].y; val bz = v[2].z - v[0].z
        val nx = ay * bz - az * by
        val ny = az * bx - ax * bz
        val nz = ax * by - ay * bx
        val len = sqrt(nx * nx + ny * ny + nz * nz)
        return if (len < 1e-6f) Triple(0f, -1f, 0f) else Triple(nx / len, ny / len, nz / len)
    }

    private fun vec(a: JsonArray) = Vector3f(a[0].asFloat, a[1].asFloat, a[2].asFloat)

    private fun floats(a: JsonArray?): FloatArray = a?.map { it.asFloat }?.toFloatArray() ?: floatArrayOf(0f, 0f, 0f)

    private fun resource(path: String): ByteArray? =
        DuskAccessories::class.java.getResourceAsStream(ROOT + path)?.use { it.readBytes() }
}
