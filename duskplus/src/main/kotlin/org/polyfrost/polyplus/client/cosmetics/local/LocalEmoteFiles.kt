package org.polyfrost.polyplus.client.cosmetics.local

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.polyfrost.polyplus.client.bedrock.animation.BedrockAnimation
import org.polyfrost.polyplus.client.bedrock.animation.BedrockAnimationParser
import org.polyfrost.polyplus.client.bedrock.geometry.BedrockGeometryParser
import org.polyfrost.polyplus.client.bedrock.geometry.PlayerModelBone
import org.polyfrost.polyplus.client.emotes.Emote
import org.polyfrost.polyplus.client.emotes.EmoteClip
import org.polyfrost.polyplus.client.emotes.conditions.EmoteRules
import org.polyfrost.polyplus.client.emotes.rig.EmoteRig
import org.polyfrost.polyplus.PolyPlusConstants
import net.minecraft.resources.Identifier
import java.nio.file.Files
import java.nio.file.Path

/** One clip an emote plays. [loops] is how many times it runs before the next clip begins; the last one's is not set. */
internal data class LocalEmoteStep(val clip: String, val loops: Int = 0)

/** What an emote's `settings.json` says about playing it. */
internal data class LocalEmoteRules(
    /** walking about ends it */
    val interruptsOnMovement: Boolean = false,
    /** swinging an arm does not end it */
    val allowSwinging: Boolean = false,
    /** how long it takes to settle in, in ms; null for the usual */
    val transitionMs: Int? = null,
    /** how long a preview plays it before starting it again, in seconds; null when it only ends by itself */
    val previewResetSeconds: Float? = null,
)

/** A category of the catalog: what the listing calls it and where it comes in one. */
internal data class LocalCategory(val label: String, val order: Double)

/** An emote read from a folder on disk rather than fetched from a service. */
internal data class LocalEmote(
    /** its folder's name, e.g. `wave_r` */
    val key: String,
    /** its group folder's name, e.g. `basic` */
    val groupKey: String,
    val name: String,
    val folder: Path,
    /** the category it is listed under: the one its metadata ranks first */
    val category: LocalCategory?,
    /** every clip its animation file holds, by name, in the file's order */
    val clips: Map<String, BedrockAnimation>,
    /** the clips that play, in order */
    val steps: List<LocalEmoteStep>,
    val rules: LocalEmoteRules,
    /** a rig given in code, for emotes that ship without their own (DuskClient's) */
    val rig: org.polyfrost.polyplus.client.bedrock.geometry.BedrockGeometry? = null,
) {
    /** the skeleton its clips pose: bones and pivots, nothing drawn */
    val rigFile: Path get() = folder.resolve("$key.geometry.steve.json")
}

internal data class LocalEmoteScan(val emotes: List<LocalEmote>, val skipped: Map<String, String>)

/**
 * Reading the emotes of a local catalog. Nothing here needs the game running.
 * <p>
 * An emote is `emotes/<group>/<id>/` with `<id>.animations.json`,
 * `<id>.geometry.steve.json` (the rig), `<id>.cosmetic-metadata.json` and `<id>.settings.json`.
 * Its animation file holds every clip that was ever made for it; the `triggers` in the
 * same file say which one starts the emote, how many times it runs, and which one follows.
 */
internal object LocalEmoteFiles {
    /** a preview reset later than this is a way of saying the emote is never restarted */
    private const val PREVIEW_RESET_MAX_SECONDS = 60.0 * 60.0

    /** after this many seconds, "movement ends it" is a way of saying it never does */
    private const val MOVEMENT_MAX_SECONDS = 60.0

    private const val MAX_STEPS = 32

    fun scan(root: Path): LocalEmoteScan {
        val emoteRoot = root.resolve("emotes")
        if (!Files.isDirectory(emoteRoot)) return LocalEmoteScan(emptyList(), emptyMap())
        val categories = readCategories(root.resolve("configuration/categories"))

        val emotes = ArrayList<LocalEmote>()
        val skipped = LinkedHashMap<String, String>()
        for (group in emoteRoot.sortedDirectories()) {
            for (folder in group.sortedDirectories()) {
                val key = folder.fileName.toString()
                try {
                    val emote = read(folder, key, group.fileName.toString(), categories)
                    if (emote == null) {
                        skipped["${group.fileName}/$key"] = "no animation file or no rig"
                    } else {
                        emotes += emote
                    }
                } catch (e: Exception) {
                    skipped["${group.fileName}/$key"] = e.message ?: e.javaClass.simpleName
                }
            }
        }
        return LocalEmoteScan(emotes, skipped)
    }

    private fun read(folder: Path, key: String, groupKey: String, categories: Map<String, LocalCategory>): LocalEmote? {
        val animationFile = folder.resolve("$key.animations.json")
        if (!Files.isRegularFile(animationFile) || !Files.isRegularFile(folder.resolve("$key.geometry.steve.json"))) return null

        val clips = Files.newInputStream(animationFile).use(BedrockAnimationParser::parseStream).animations
        if (clips.isEmpty()) return null
        val triggers = runCatching { JsonParser.parseString(Files.readString(animationFile)).asJsonObject.get("triggers") }.getOrNull()

        val metadata = runCatching { JsonParser.parseString(Files.readString(folder.resolve("$key.cosmetic-metadata.json"))).asJsonObject }.getOrNull()
        val name = metadata?.getAsJsonObject("display_name")?.string("en_us")?.takeIf { it.isNotBlank() } ?: LocalCatalogFiles.label(key)
        // an item's categories carry a rank; the lowest comes first in a listing
        val category = metadata?.getAsJsonObject("categories")?.entrySet()
            ?.sortedBy { it.value.takeIf { it.isJsonPrimitive }?.asDouble ?: 0.0 }
            ?.firstNotNullOfOrNull { categories[it.key] }

        return LocalEmote(
            key,
            groupKey,
            name,
            folder,
            category,
            clips,
            playingOrder(triggers, clips.keys),
            readRules(folder.resolve("$key.settings.json")),
        )
    }

    /**
     * `configuration/categories/<id>.category-metadata.json`: each category's display name and
     * the place its `order` gives it in a listing (smaller comes first).
     */
    fun readCategories(folder: Path): Map<String, LocalCategory> {
        val out = HashMap<String, LocalCategory>()
        if (!Files.isDirectory(folder)) return out
        for (file in folder.sortedFiles("category-metadata.json")) {
            runCatching {
                val element = JsonParser.parseString(Files.readString(file)).asJsonObject
                val label = element.getAsJsonObject("display_name")?.string("en_us")?.takeIf { it.isNotBlank() } ?: return@runCatching
                val id = element.string("id").ifEmpty { file.fileName.toString().substringBefore('.') }
                out[id.uppercase()] = LocalCategory(label, element.number("order") ?: 0.0)
            }
        }
        return out
    }

    /**
     * What the emote player runs for an emote: its rig, the clips its trigger has play in that
     * order, and what its settings say about playing it. Null when its rig cannot be read.
     *
     * @param partOf the player part a bone of the rig names, or null
     */
    fun build(
        emote: LocalEmote,
        id: Int,
        partOf: (String) -> PlayerModelBone? = { PlayerModelBone.fromBedrockNameOrNull(it) },
    ): Emote? {
        val geometry = emote.rig ?: Files.newInputStream(emote.rigFile).use { BedrockGeometryParser.parse(it) }
        val rig = EmoteRig.of(geometry, partOf)
        val steps = emote.steps.mapNotNull { step -> emote.clips[step.clip]?.let { EmoteClip(it, step.loops) } }
        if (steps.isEmpty()) return null
        val rules = emote.rules
        return Emote(
            id = Identifier.fromNamespaceAndPath(PolyPlusConstants.ID, "local/$id/emote"),
            animation = steps.first().animation,
            rules = EmoteRules(
                allowWalking = !rules.interruptsOnMovement,
                allowSprinting = !rules.interruptsOnMovement,
                allowSwinging = rules.allowSwinging,
            ),
            rig = rig,
            // one clip that is simply played needs no sequence
            sequence = steps.takeIf { it.size > 1 || it.first().loops > 0 }.orEmpty(),
            blendInMs = rules.transitionMs?.toFloat() ?: 0f,
            previewResetSeconds = rules.previewResetSeconds,
        )
    }

    /**
     * The clips an emote plays, from the `triggers` of its file: the first trigger names
     * the clip that starts it and how many times that runs; its `on_complete` names the
     * next one, and so on. Clips the triggers never reach (earlier takes, kept in the file)
     * are not played. A file without a usable trigger plays its clips in file order.
     */
    fun playingOrder(triggers: JsonElement?, clips: Set<String>): List<LocalEmoteStep> {
        val steps = ArrayList<LocalEmoteStep>()
        var trigger: JsonObject? = (triggers as? JsonArray)?.firstOrNull() as? JsonObject ?: triggers as? JsonObject
        var visited = 0
        while (trigger != null && visited++ < MAX_STEPS) {
            val name = trigger.string("name")
            if (name.isNotEmpty() && name in clips) steps += LocalEmoteStep(name, trigger.int("loops") ?: 0)
            trigger = trigger.get("on_complete") as? JsonObject
        }
        return steps.ifEmpty { clips.map { LocalEmoteStep(it) } }
    }

    /**
     * `INTERRUPTS_EMOTE` says what ends the emote: movement when `MOVEMENT` is true (with
     * `MOVEMENT_ACTIVE_AFTER` as a grace period in seconds, so an emote can be walked through
     * when it is absent or very long), and a swing of the arm unless `ARM_SWING` or `ATTACK`
     * says false. `TRANSITION_DELAY` is how long it takes to settle in, in ms;
     * `PREVIEW_RESET_TIME` is how many seconds a preview plays it before starting it again.
     */
    fun readRules(file: Path): LocalEmoteRules {
        if (!Files.isRegularFile(file)) return LocalEmoteRules()
        return try {
            var rules = LocalEmoteRules()
            for (element in JsonParser.parseString(Files.readString(file)).asJsonArray) {
                val rule = element.asJsonObject
                if (rule.has("enabled") && !rule.get("enabled").asBoolean) continue
                val data = rule.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
                when (rule.string("type")) {
                    "INTERRUPTS_EMOTE" -> rules = rules.copy(
                        interruptsOnMovement = data.flag("MOVEMENT") && (data.number("MOVEMENT_ACTIVE_AFTER") ?: 0.0) < MOVEMENT_MAX_SECONDS,
                        allowSwinging = data.isFalse("ARM_SWING") || data.isFalse("ATTACK"),
                    )
                    "TRANSITION_DELAY" -> data.number("time")?.let { rules = rules.copy(transitionMs = it.toInt()) }
                    "PREVIEW_RESET_TIME" -> data.number("time")
                        ?.takeIf { it in 0.5..PREVIEW_RESET_MAX_SECONDS }
                        ?.let { rules = rules.copy(previewResetSeconds = it.toFloat()) }
                }
            }
            rules
        } catch (e: Exception) {
            LocalEmoteRules()
        }
    }

    /**
     * The definition id of each emote, by folder name. Ids already written to the ledger
     * file are kept, so an emote keeps its id when the catalog grows and the emote wheel's
     * slots still name what they did; emotes new since the last read get the next free ids.
     */
    fun assignIds(ledger: Path, keys: Collection<String>, firstId: Int): Map<String, Int> {
        val ids = LinkedHashMap<String, Int>()
        runCatching {
            for ((key, value) in JsonParser.parseString(Files.readString(ledger)).asJsonObject.entrySet()) {
                val id = value.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asInt ?: continue
                if (id in firstId until firstId + ID_SPAN && id !in ids.values) ids[key] = id
            }
        }
        var next = firstId
        for (key in keys.sorted()) {
            if (key in ids) continue
            while (next in ids.values) next++
            ids[key] = next
        }
        val out = JsonObject()
        for (key in keys.sorted()) out.addProperty(key, ids.getValue(key))
        runCatching {
            Files.createDirectories(ledger.parent)
            Files.writeString(ledger, out.toString())
        }
        return keys.associateWith { ids.getValue(it) }
    }

    /** how many ids [assignIds] may hand out from its first */
    private const val ID_SPAN = 100_000

    private fun JsonObject.string(key: String): String = get(key)?.takeIf { it.isJsonPrimitive }?.asString ?: ""

    private fun JsonObject.flag(key: String): Boolean = get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean ?: false

    private fun JsonObject.isFalse(key: String): Boolean = get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean == false

    private fun JsonObject.number(key: String): Double? = get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asDouble

    private fun JsonObject.int(key: String): Int? = number(key)?.toInt()

    private fun Path.sortedDirectories(): List<Path> {
        if (!Files.isDirectory(this)) return emptyList()
        return Files.list(this).use { stream -> stream.filter { Files.isDirectory(it) }.sorted().toList() }
    }

    private fun Path.sortedFiles(suffix: String): List<Path> {
        if (!Files.isDirectory(this)) return emptyList()
        return Files.list(this).use { stream -> stream.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(suffix) }.sorted().toList() }
    }
}
