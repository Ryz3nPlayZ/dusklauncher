package org.polyfrost.polyplus.client.cosmetics.local

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.polyfrost.polyplus.client.bedrock.geometry.BedrockGeometryParser
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** One look of a local cosmetic: what the wardrobe calls it, and the PNG drawn with it. */
internal data class LocalLook(val label: String, val texture: Path)

/** The compatibility rules that ship next to a local cosmetic. */
internal data class LocalRules(
    /** looks in the order the cosmetic lists them; the first is its default look */
    val looks: List<String> = emptyList(),
    /** slots (folder names) this cannot be worn together with */
    val exclusiveSlots: Set<String> = emptySet(),
    /** other cosmetic key -> bones of that one to hide while both are worn */
    val hiddenBonesOf: Map<String, Set<String>> = emptyMap(),
)

/** A cosmetic read from a folder on disk rather than fetched from a service. */
internal data class LocalCosmetic(
    /** its folder's name, e.g. `cowboy_hat` */
    val key: String,
    /** its slot folder's name, e.g. `hat` */
    val slotKey: String,
    val name: String,
    val folder: Path,
    val looks: List<LocalLook>,
    /** skin models it has geometry for, `wide` and optionally `slim` */
    val models: List<String>,
    val rules: LocalRules,
    val groupId: Int,
    /** look label -> skin model -> definition id */
    val definitions: Map<String, Map<String, Int>>,
) {
    fun definitionId(look: String?, model: String): Int? {
        val wanted = looks.firstOrNull { it.label == look } ?: looks.first()
        return definitions[wanted.label]?.get(model) ?: definitions[wanted.label]?.values?.firstOrNull()
    }
}

internal data class LocalScan(val cosmetics: List<LocalCosmetic>, val skipped: Map<String, String>)

/** What the equip file holds: the cosmetic worn in each slot, and the look picked for each. */
internal data class LocalSavedEquips(
    val bySlot: Map<String, String> = emptyMap(),
    val looks: Map<String, String> = emptyMap(),
)

/** One change to what is worn: a cosmetic on in its slot, or (with no cosmetic) its slot emptied. */
internal data class LocalChange(val slotKey: String?, val cosmeticKey: String?, val lookLabel: String? = null)

/**
 * Reading and writing the local catalog's files. Nothing here needs the game running.
 * <p>
 * A catalog is `cosmetics/<slot>/<id>/` with `<id>.cosmetic-metadata.json`,
 * `<id>.geometry.steve.json` (and `.alex.json` for slim skins), `<id>.settings.json`,
 * `<id>.animations.json`, a `texture.png`, and looks under `variants/<name>/texture.png`.
 */
internal object LocalCatalogFiles {
    const val WIDE = "wide"
    const val SLIM = "slim"

    private const val LOOK_PREFIX = "variant:"
    private val BONE_RULES = setOf("COSMETIC_BONE_HIDING", "EXTERNAL_HIDDEN_BONE", "ARMOR_HANDLING")

    /** @param firstGroupId ids handed out to groups and definitions start here and count up in file order */
    fun scan(root: Path, slots: Set<String>, firstGroupId: Int, firstDefinitionId: Int): LocalScan {
        val cosmetics = ArrayList<LocalCosmetic>()
        val skipped = LinkedHashMap<String, String>()
        val wearableRoot = root.resolve("cosmetics")
        if (!Files.isDirectory(wearableRoot)) return LocalScan(emptyList(), mapOf("catalog" to "no cosmetics folder under $root"))

        var groupId = firstGroupId
        var definitionId = firstDefinitionId
        for (slotDir in wearableRoot.sortedDirectories().filter { it.fileName.toString() in slots }) {
            for (folder in slotDir.sortedDirectories()) {
                val key = folder.fileName.toString()
                try {
                    val cosmetic = read(folder, slotDir.fileName.toString(), groupId)
                    if (cosmetic == null) {
                        skipped["${slotDir.fileName}/$key"] = "nothing to draw"
                        continue
                    }
                    val definitions = LinkedHashMap<String, Map<String, Int>>()
                    for (look in cosmetic.looks) {
                        val byModel = LinkedHashMap<String, Int>()
                        for (model in cosmetic.models) byModel[model] = definitionId++
                        definitions[look.label] = byModel
                    }
                    cosmetics += cosmetic.copy(definitions = definitions)
                    groupId++
                } catch (e: Exception) {
                    skipped["${slotDir.fileName}/$key"] = e.message ?: e.javaClass.simpleName
                }
            }
        }
        return LocalScan(cosmetics, skipped)
    }

    private fun read(folder: Path, slotKey: String, groupId: Int): LocalCosmetic? {
        val key = folder.fileName.toString()
        val wide = folder.resolve("$key.geometry.steve.json")
        if (!Files.isRegularFile(wide)) return null
        // effects made of particles alone have nothing for the engine to draw
        if (Files.newInputStream(wide).use(BedrockGeometryParser::parse).bones.values.none { it.cubes.isNotEmpty() }) return null

        val name = displayName(folder.resolve("$key.cosmetic-metadata.json")) ?: label(key)
        val rules = readRules(folder.resolve("$key.settings.json"))
        val looks = looks(folder, key, rules.looks, name)
        if (looks.isEmpty()) return null
        val models = if (Files.isRegularFile(folder.resolve("$key.geometry.alex.json"))) listOf(WIDE, SLIM) else listOf(WIDE)
        return LocalCosmetic(key, slotKey, name, folder, looks, models, rules.copy(looks = emptyList()), groupId, emptyMap())
    }

    /** the looks on disk: those the settings list come first, in that order; else the plain texture */
    private fun looks(folder: Path, key: String, listed: List<String>, name: String): List<LocalLook> {
        val variantRoot = folder.resolve("variants")
        val onDisk = variantRoot.sortedDirectories()
            .filter { Files.isRegularFile(it.resolve("texture.png")) }
            .associateByTo(LinkedHashMap()) { it.fileName.toString() }
        val out = ArrayList<LocalLook>()
        for (variant in listed) {
            onDisk.remove(variant)?.let { out += LocalLook(label(variant), it.resolve("texture.png")) }
        }
        for (left in onDisk.keys.sorted()) {
            out += LocalLook(label(left), onDisk.getValue(left).resolve("texture.png"))
        }
        if (out.isEmpty()) {
            val plain = folder.resolve("$key.texture.png")
            if (Files.isRegularFile(plain)) out += LocalLook(name, plain)
        }
        return out
    }

    /**
     * The `settings.json` next to a cosmetic: an array of rules. `VARIANTS` lists looks,
     * `MUTUALLY_EXCLUSIVE` names slots this cannot share a loadout with, and the three
     * bone rules name another cosmetic and bones of it to hide while both are worn.
     */
    fun readRules(file: Path): LocalRules {
        if (!Files.isRegularFile(file)) return LocalRules()
        return try {
            val looks = ArrayList<String>()
            val exclusive = LinkedHashSet<String>()
            val hidden = LinkedHashMap<String, Set<String>>()
            for (element in JsonParser.parseString(Files.readString(file)).asJsonArray) {
                val rule = element.asJsonObject
                if (rule.has("enabled") && !rule.get("enabled").asBoolean) continue
                val type = rule.string("type")
                val other = rule.string("id")
                val data = rule.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
                when (type) {
                    "VARIANTS" -> (data.get("variants") as? JsonArray)?.forEach { looks += it.asJsonObject.string("name") }
                    "MUTUALLY_EXCLUSIVE" -> (data.get("slots") as? JsonArray)?.forEach { exclusive += it.asString.uppercase() }
                    else -> if (other.isNotEmpty() && other != "UNUSED" && type in BONE_RULES) {
                        hidden[other] = data.entrySet().filter { it.value.takeIf { it.isJsonPrimitive }?.asBoolean == true }.mapTo(LinkedHashSet()) { it.key }
                    }
                }
            }
            LocalRules(looks, exclusive, hidden)
        } catch (e: Exception) {
            LocalRules()
        }
    }

    fun readEquips(file: Path): LocalSavedEquips {
        if (!Files.isRegularFile(file)) return LocalSavedEquips()
        return try {
            val bySlot = LinkedHashMap<String, String>()
            val looks = LinkedHashMap<String, String>()
            for ((key, value) in JsonParser.parseString(Files.readString(file)).asJsonObject.entrySet()) {
                if (key.startsWith(LOOK_PREFIX)) looks[key.substring(LOOK_PREFIX.length)] = value.asString else bySlot[key] = value.asString
            }
            LocalSavedEquips(bySlot, looks)
        } catch (e: Exception) {
            LocalSavedEquips()
        }
    }

    fun writeEquips(file: Path, saved: LocalSavedEquips) {
        val out = JsonObject()
        saved.bySlot.forEach { (slot, key) -> out.addProperty(slot, key) }
        saved.looks.forEach { (key, look) -> out.addProperty(LOOK_PREFIX + key, look) }
        Files.createDirectories(file.parent)
        // temp + rename: a crash mid-write must not blank every equip
        val tmp = file.resolveSibling(file.fileName.toString() + ".tmp")
        Files.writeString(tmp, out.toString())
        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    /**
     * Wears a cosmetic in its slot, or empties the slot. Whatever is worn that cannot be
     * worn with the new cosmetic comes off, whichever of the two named the clash.
     *
     * @param find a cosmetic by key, any letter case; null when the catalog does not have it
     */
    fun apply(saved: LocalSavedEquips, change: LocalChange, find: (String) -> LocalCosmetic?): LocalSavedEquips {
        val bySlot = LinkedHashMap(saved.bySlot)
        val looks = LinkedHashMap(saved.looks)
        val cosmetic = change.cosmeticKey?.let(find)
        val slot = (change.slotKey ?: cosmetic?.slotKey)?.uppercase() ?: return saved
        bySlot.keys.filter { it.equals(slot, ignoreCase = true) }.forEach(bySlot::remove)
        if (cosmetic == null) return LocalSavedEquips(bySlot, looks)

        val it = bySlot.entries.iterator()
        while (it.hasNext()) {
            val worn = find(it.next().value) ?: continue
            val clash = worn.rules.exclusiveSlots.any { it.equals(slot, ignoreCase = true) } ||
                cosmetic.rules.exclusiveSlots.any { it.equals(worn.slotKey, ignoreCase = true) }
            if (clash) it.remove()
        }
        bySlot[slot] = cosmetic.key.uppercase()
        if (change.lookLabel != null) looks[cosmetic.key.uppercase()] = change.lookLabel
        return LocalSavedEquips(bySlot, looks)
    }

    private fun displayName(file: Path): String? {
        if (!Files.isRegularFile(file)) return null
        return runCatching {
            JsonParser.parseString(Files.readString(file)).asJsonObject.getAsJsonObject("display_name")?.string("en_us")
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    /** `dark_blue` reads as `Dark blue` */
    fun label(name: String): String {
        val words = name.replace('_', ' ').trim()
        return words.replaceFirstChar { it.uppercase() }
    }

    private fun JsonObject.string(key: String): String =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString ?: ""

    private fun Path.sortedDirectories(): List<Path> {
        if (!Files.isDirectory(this)) return emptyList()
        return Files.list(this).use { stream -> stream.filter { Files.isDirectory(it) }.sorted().toList() }
    }
}
