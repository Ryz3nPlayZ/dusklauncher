package org.polyfrost.polyplus.client.cosmetics.runtime

import net.minecraft.resources.Identifier
import org.polyfrost.polyplus.client.bedrock.animation.BedrockAnimation
import org.polyfrost.polyplus.client.bedrock.model.BedrockEffectModel
import org.polyfrost.polyplus.client.network.http.responses.BodySlot

data class AttachedCosmetic(
    val id: Identifier,
    val slot: BodySlot,
    val texture: Identifier,
    val model: BedrockEffectModel,
    val animation: BedrockAnimation? = null,
    val scale: Float = 1f,
    val textureFrameCount: Int = 1,
    // how long one frame of an animated texture stays on screen, in game ticks
    val frameTicks: Float = 4f,
    // when it came from a local folder: its key there, and the bones it hides in other local
    // cosmetics while both are worn (that cosmetic's key -> its bones, as the engine names them)
    val localKey: String? = null,
    val hidesBonesOf: Map<String, Set<String>> = emptyMap(),
)
