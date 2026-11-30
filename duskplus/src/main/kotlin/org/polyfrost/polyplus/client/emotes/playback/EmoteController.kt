package org.polyfrost.polyplus.client.emotes.playback

//? if > 1.8.9 {
import net.minecraft.client.player.AbstractClientPlayer
//?} else {
/*import net.minecraft.client.entity.living.player.ClientPlayerEntity as AbstractClientPlayer
import net.minecraft.client.Minecraft
*///?}
import org.polyfrost.polyplus.client.bedrock.animation.BedrockAnimation
import org.polyfrost.polyplus.client.bedrock.BedrockConstants
import org.polyfrost.polyplus.client.bedrock.animation.LoopMode
import org.polyfrost.polyplus.client.bedrock.playback.AnimationSampler
import org.polyfrost.polyplus.client.bedrock.playback.BedrockAnimationPlayback
import org.polyfrost.polyplus.client.bedrock.playback.BoneTransform
import org.polyfrost.polyplus.client.emotes.Emote
import org.polyfrost.polyplus.client.emotes.EmoteClip
import org.polyfrost.polyplus.client.emotes.conditions.EmoteConditions
import org.polyfrost.polyplus.client.render.PlayerRenderContext
import org.polyfrost.polyplus.client.render.PolyPlayerModel as PlayerModel

//? if >= 1.21.11 {
import net.minecraft.util.Util
//?}

//? if < 1.21.11 && > 1.8.9 {
/*import net.minecraft.Util
*///?}

//? if = 1.8.9 {
/*private object Util {
    fun getMillis(): Long = Minecraft.getTime()
}
*///?}

private const val BLEND_MS = 140f

/**
 * What one player is emoting. An emote settles in from the player's own pose, plays
 * its clips in order (a clip that is to hand over runs its [EmoteClip.loops] times,
 * the last one loops, holds or ends as it says), and fades back out when it is
 * stopped or the player does something its rules do not allow.
 */
class EmoteController {
    private var phase: Phase = Phase.Inactive

    var clock: (() -> Long)? = null

    private fun now(): Long = clock?.invoke() ?: Util.getMillis()

    val isActive: Boolean
        get() = phase !is Phase.Inactive

    fun playbackSnapshot(): EmotePlaybackSnapshot? {
        return when (val current = phase) {
            is Phase.BlendingIn -> {
                val weight = blendWeight(current.startTimeMs, current.blendMs)
                EmotePlaybackSnapshot(current.emote, current.lastSample, weight, weight)
            }
            is Phase.Playing -> EmotePlaybackSnapshot(current.emote, current.lastSample, 1f, 1f)
            is Phase.BlendingOut -> {
                val playerWeight = 1f - blendWeight(current.startTimeMs, BLEND_MS)
                EmotePlaybackSnapshot(current.emote, current.lastSample, playerWeight, 1f)
            }
            Phase.Inactive -> null
        }
    }

    private fun blendWeight(startTimeMs: Long, durationMs: Float): Float {
        return ((now() - startTimeMs) / durationMs).coerceIn(0f, 1f)
    }

    fun play(emote: Emote) {
        val molangVariables = mutableMapOf<String, Float>()
        AnimationSampler.runInitialize(emote.clips.first().animation, molangVariables)
        phase = Phase.BlendingIn(
            emote = emote,
            steps = emote.clips,
            startTimeMs = now(),
            blendMs = emote.blendInMs.takeIf { it > 0f } ?: BLEND_MS,
            molangVariables = molangVariables,
        )
    }

    fun stop() {
        phase = Phase.Inactive
    }

    fun tick(player: AbstractClientPlayer) {
        when (val current = phase) {
            is Phase.BlendingIn -> if (!EmoteConditions.allows(player, current.emote.rules)) {
                beginBlendOut(current.emote, current.lastSample)
            }
            is Phase.Playing -> if (!EmoteConditions.allows(player, current.emote.rules)) {
                beginBlendOut(current.emote, current.lastSample)
            }
            else -> Unit
        }
    }

    fun applyToModel(model: PlayerModel, renderContext: PlayerRenderContext): Map<String, BoneTransform> {
        return when (val current = phase) {
            is Phase.Inactive -> emptyMap()
            is Phase.BlendingIn -> applyBlendingIn(model, renderContext, current)
            is Phase.Playing -> applyPlaying(model, renderContext, current)
            is Phase.BlendingOut -> applyBlendingOut(model, current)
        }
    }

    private fun applyBlendingIn(model: PlayerModel, renderContext: PlayerRenderContext, blending: Phase.BlendingIn): Map<String, BoneTransform> {
        val progress = blendWeight(blending.startTimeMs, blending.blendMs)

        val clip = blending.steps[blending.index]
        val sample = sampleAnimation(blending.emote, clip.animation, clipTime(clip, blending.startTimeMs), renderContext, blending.molangVariables)
        blending.lastSample = sample
        applyWeighted(model, blending.emote, sample, progress)

        if (progress >= 1f) {
            phase = Phase.Playing(
                emote = blending.emote,
                steps = blending.steps,
                index = blending.index,
                stepStartMs = blending.startTimeMs,
                molangVariables = blending.molangVariables,
                lastSample = sample,
            )
        }
        return sample
    }

    private fun applyPlaying(model: PlayerModel, renderContext: PlayerRenderContext, playing: Phase.Playing): Map<String, BoneTransform> {
        handOver(playing)
        val clip = playing.steps[playing.index]
        val timeTicks = clipTime(clip, playing.stepStartMs)

        if (playing.index == playing.steps.lastIndex && clip.animation.loop == LoopMode.ONCE && timeTicks >= clip.animation.lengthTicks) {
            val lastSample = sampleAnimation(playing.emote, clip.animation, timeTicks, renderContext, playing.molangVariables)
            beginBlendOut(playing.emote, lastSample)
            applyWeighted(model, playing.emote, lastSample, 1f)
            return lastSample
        }

        val sample = sampleAnimation(playing.emote, clip.animation, timeTicks, renderContext, playing.molangVariables)
        playing.lastSample = sample
        applyWeighted(model, playing.emote, sample, 1f)
        return sample
    }

    /** moves on to the next clip once the current one has run as many times as it is meant to */
    private fun handOver(playing: Phase.Playing) {
        while (playing.index < playing.steps.lastIndex) {
            val clip = playing.steps[playing.index]
            // counted on the raw clock: a looping clip's own time starts over at each pass
            if (elapsedTicks(playing.stepStartMs) < clip.animation.lengthTicks * maxOf(clip.loops, 1)) return
            playing.index++
            playing.stepStartMs = now()
            AnimationSampler.runInitialize(playing.steps[playing.index].animation, playing.molangVariables)
        }
    }

    private fun applyBlendingOut(model: PlayerModel, blending: Phase.BlendingOut): Map<String, BoneTransform> {
        val playerWeight = 1f - blendWeight(blending.startTimeMs, BLEND_MS)

        applyWeighted(model, blending.emote, blending.lastSample, playerWeight)

        if (playerWeight <= 0f) {
            stop()
        }
        return blending.lastSample
    }

    private fun elapsedTicks(stepStartMs: Long): Float = (now() - stepStartMs) / BedrockConstants.MS_PER_TICK

    /** ticks into the clip: a looping one starts over, one that holds stays on its last frame */
    private fun clipTime(clip: EmoteClip, stepStartMs: Long): Float {
        return BedrockAnimationPlayback.resolveTimeTicks(clip.animation, elapsedTicks(stepStartMs))
    }

    private fun sampleAnimation(
        emote: Emote,
        animation: BedrockAnimation,
        timeTicks: Float,
        renderContext: PlayerRenderContext,
        molangVariables: MutableMap<String, Float>,
    ): Map<String, BoneTransform> {
        val rig = emote.rig
            ?: return AnimationSampler.sample(
                animation = animation,
                timeTicks = timeTicks,
                renderContext = renderContext,
                molangVariables = molangVariables,
            )
        return rig.pose(animation, timeTicks, renderContext, molangVariables)
    }

    private fun beginBlendOut(emote: Emote, lastSample: Map<String, BoneTransform>) {
        phase = Phase.BlendingOut(
            emote = emote,
            lastSample = lastSample,
            startTimeMs = now(),
        )
    }

    private fun applyWeighted(model: PlayerModel, emote: Emote, sample: Map<String, BoneTransform>, weight: Float) {
        if (!emote.rules.allowVanillaPose) {
            ModelPoseApplicator.resetAnimatedPlayerBones(model, sample.keys)
        }
        ModelPoseApplicator.apply(model, sample, weight)
    }

    private sealed class Phase {
        data object Inactive : Phase()

        data class BlendingIn(
            val emote: Emote,
            val steps: List<EmoteClip>,
            val index: Int = 0,
            val startTimeMs: Long,
            val blendMs: Float,
            val molangVariables: MutableMap<String, Float>,
            var lastSample: Map<String, BoneTransform> = emptyMap(),
        ) : Phase()

        data class Playing(
            val emote: Emote,
            val steps: List<EmoteClip>,
            var index: Int,
            var stepStartMs: Long,
            val molangVariables: MutableMap<String, Float>,
            var lastSample: Map<String, BoneTransform> = emptyMap(),
        ) : Phase()

        data class BlendingOut(
            val emote: Emote,
            val lastSample: Map<String, BoneTransform>,
            val startTimeMs: Long,
        ) : Phase()
    }
}
