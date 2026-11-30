package org.polyfrost.polyplus.client.emotes

import net.minecraft.resources.Identifier
import org.polyfrost.polyplus.client.bedrock.animation.BedrockAnimation
import org.polyfrost.polyplus.client.emotes.conditions.EmoteRules
import org.polyfrost.polyplus.client.emotes.effects.EmoteEffect
import org.polyfrost.polyplus.client.emotes.rig.EmoteRig

data class Emote(
    val id: Identifier,
    val animation: BedrockAnimation,
    val effects: List<EmoteEffect> = emptyList(),
    val rules: EmoteRules = EmoteRules.DEFAULT,
    /** the skeleton its clips pose, when they pose more than the player's own six parts by name */
    val rig: EmoteRig? = null,
    /** the clips played one after another; empty plays [animation] alone */
    val sequence: List<EmoteClip> = emptyList(),
    /** how long the emote takes to settle in from the player's own pose; 0 for the usual 140 ms */
    val blendInMs: Float = 0f,
    /** how long a preview plays it before starting it again; null when it only ends by itself */
    val previewResetSeconds: Float? = null,
) {
    /** every clip in playing order, one for an emote with a single animation */
    val clips: List<EmoteClip> get() = sequence.ifEmpty { listOf(EmoteClip(animation)) }
}

/** One clip of an emote's sequence. [loops] is how many times it runs before the next clip begins. */
data class EmoteClip(
    val animation: BedrockAnimation,
    val loops: Int = 0,
)
