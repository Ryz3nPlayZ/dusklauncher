package org.polyfrost.polyplus.client.cosmetics.local

import org.polyfrost.polyplus.client.bedrock.animation.BedrockAnimationParser
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.streams.asSequence

/**
 * DuskClient's emotes folder (`<game>/emotes`): every `.json` animation file in it, subfolders too,
 * each animation in a file one emote. They ship without a rig, so they pose the plain player rig,
 * and their bone names are read the way DuskClient reads them (`right_arm`, `torso` and so on).
 */
internal object DuskEmotes {
    const val FOLDER = "emotes"
    private const val KEY_PREFIX = "duskclient_emote_"
    private const val MAX_DEPTH = 4
    private val CATEGORY = LocalCategory("Dusk", 1_000.0)

    fun scan(root: Path): LocalEmoteScan {
        if (!Files.isDirectory(root)) return LocalEmoteScan(emptyList(), emptyMap())
        val emotes = ArrayList<LocalEmote>()
        val skipped = LinkedHashMap<String, String>()
        val files = Files.walk(root, MAX_DEPTH).use { stream ->
            stream.asSequence().filter { Files.isRegularFile(it) && it.toString().lowercase(Locale.ROOT).endsWith(".json") }.sorted().toList()
        }
        val seen = HashSet<String>()
        for (file in files) {
            val relative = root.relativize(file).toString()
            try {
                val clips = Files.newInputStream(file).use(BedrockAnimationParser::parseStream).animations
                if (clips.isEmpty()) {
                    skipped[relative] = "no animations"
                    continue
                }
                for ((clipName, clip) in clips) {
                    val renamed = clip.copy(boneAnimations = clip.boneAnimations.mapKeys { (bone, _) -> playerBone(bone) ?: bone })
                    val key = KEY_PREFIX + (relative.substringBeforeLast('.') + "_" + clipName).lowercase(Locale.ROOT)
                        .replace(Regex("[^a-z0-9_]"), "_")
                    if (!seen.add(key)) continue
                    emotes += LocalEmote(
                        key = key,
                        groupKey = "duskclient",
                        name = label(clipName),
                        folder = file.parent,
                        category = CATEGORY,
                        clips = mapOf(clipName to renamed),
                        steps = listOf(LocalEmoteStep(clipName)),
                        rules = LocalEmoteRules(interruptsOnMovement = true),
                        rig = LocalGeometry.PLAYER,
                    )
                }
            } catch (e: Exception) {
                skipped[relative] = e.message ?: e.javaClass.simpleName
            }
        }
        return LocalEmoteScan(emotes, skipped)
    }

    /** the rig's name for a Blockbench group name, as DuskClient's EmoteAnimation.Bone.named reads it */
    private fun playerBone(raw: String): String? = when (raw.lowercase(Locale.ROOT).replace("_", "").replace(" ", "").replace("-", "")) {
        "head" -> "head"
        "body", "torso", "chest" -> "body"
        "rightarm", "armright" -> "rightArm"
        "leftarm", "armleft" -> "leftArm"
        "rightleg", "legright" -> "rightLeg"
        "leftleg", "legleft" -> "leftLeg"
        else -> null
    }

    /** `animation.wave_hello` → `Wave Hello` */
    private fun label(clip: String): String =
        clip.substringAfterLast('.').split('_', ' ', '-').filter { it.isNotEmpty() }
            .joinToString(" ") { it.replaceFirstChar { c -> c.titlecase(Locale.ROOT) } }
            .ifEmpty { clip }
}
