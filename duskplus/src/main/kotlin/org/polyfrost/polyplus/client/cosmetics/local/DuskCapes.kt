package org.polyfrost.polyplus.client.cosmetics.local

import com.google.gson.JsonParser
import org.apache.logging.log4j.LogManager
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

/**
 * DuskClient's bundled capes (`assets/duskclient/cosmetics/capes/<id>/cape.png`), listed in the
 * Capes slot and drawn by this engine's cape path. Each one is written to a cache folder in the
 * layout the cape loader reads: `cape.png` is one frame, and an animated cape also gets the whole
 * strip as `cape.<ms>ms.sheet`. Frames bigger than the cape budget are scaled down to fit.
 */
internal object DuskCapes {
    private const val ROOT = "/assets/duskclient/cosmetics/"
    private const val CACHE = "dusk/cache/duskclient-capes"
    private const val MAX_FRAME_W = 1024
    private const val MAX_FRAME_H = 512

    private val LOGGER = LogManager.getLogger("dusk/duskcapes")

    /** the slot key these are listed under; [LocalCatalog.SLOTS] maps it to the Capes slot */
    const val SLOT_KEY = "dusk_cape"
    private const val KEY_PREFIX = "duskclient_cape_"

    @Volatile
    private var dirs: Map<Int, Path> = emptyMap()

    fun owns(id: Int): Boolean = id in dirs

    /** the cache folder the cape loader reads for a definition */
    fun dir(id: Int): Path? = dirs[id]

    fun scan(firstGroupId: Int, firstDefinitionId: Int): List<LocalCosmetic> {
        val registry = resource("registry.json") ?: return emptyList<LocalCosmetic>().also { dirs = emptyMap() }
        val capes = runCatching { JsonParser.parseString(String(registry)).asJsonObject.getAsJsonArray("capes") }
            .getOrNull() ?: return emptyList()
        val out = ArrayList<LocalCosmetic>()
        val found = HashMap<Int, Path>()
        var groupId = firstGroupId
        var definitionId = firstDefinitionId
        for (element in capes) {
            try {
                val o = element.asJsonObject
                val id = o.get("id").asInt
                val png = resource("capes/$id/cape.png") ?: continue
                val image = ImageIO.read(ByteArrayInputStream(png)) ?: continue
                val dir = File(CACHE).toPath().resolve(id.toString())
                write(dir, image, o.get("frameMs")?.asLong ?: 100L)
                val name = o.get("name")?.asString ?: "Cape $id"
                val models = listOf(LocalCatalogFiles.WIDE, LocalCatalogFiles.SLIM)
                val ids = models.associateWith { definitionId++ }
                ids.values.forEach { found[it] = dir }
                out += LocalCosmetic(
                    key = "$KEY_PREFIX$id",
                    slotKey = SLOT_KEY,
                    name = name,
                    folder = dir,
                    looks = listOf(LocalLook(name, dir.resolve("cape.png"))),
                    models = models,
                    rules = LocalRules(),
                    groupId = groupId++,
                    definitions = mapOf(name to ids),
                )
            } catch (e: Exception) {
                LOGGER.warn("DuskClient cape {} could not be read", element, e)
            }
        }
        dirs = found
        return out
    }

    /** a cape texture is 2:1, so a taller image is a strip of 2:1 frames stacked top to bottom */
    private fun write(dir: Path, image: BufferedImage, frameMs: Long) {
        Files.createDirectories(dir)
        dir.toFile().listFiles()?.forEach { it.delete() }
        val fw = image.width
        val fh = maxOf(1, fw / 2)
        val frames = if (image.height > fh && image.height % fh == 0) image.height / fh else 1
        val scale = minOf(1.0, MAX_FRAME_W.toDouble() / fw, MAX_FRAME_H.toDouble() / fh)
        val sw = maxOf(1, (fw * scale).toInt())
        val sh = if (frames > 1) maxOf(1, (fh * scale).toInt()) else maxOf(1, (image.height * scale).toInt())
        val sheet = if (scale < 1.0) resize(image, sw, sh * frames) else image
        ImageIO.write(if (frames > 1) sheet.getSubimage(0, 0, sw, sh) else sheet, "png", dir.resolve("cape.png").toFile())
        if (frames > 1) ImageIO.write(sheet, "png", dir.resolve("cape.${frameMs.coerceIn(50, 5000)}ms.sheet").toFile())
    }

    private fun resize(image: BufferedImage, w: Int, h: Int): BufferedImage {
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR)
        g.drawImage(image, 0, 0, w, h, null)
        g.dispose()
        return out
    }

    private fun resource(path: String): ByteArray? =
        DuskCapes::class.java.getResourceAsStream(ROOT + path)?.use { it.readBytes() }
}
