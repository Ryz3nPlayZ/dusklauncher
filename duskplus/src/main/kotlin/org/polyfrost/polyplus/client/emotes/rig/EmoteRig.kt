package org.polyfrost.polyplus.client.emotes.rig

import org.joml.Matrix3f
import org.joml.Matrix4f
import org.joml.Quaternionf
import org.joml.Vector3f
import org.polyfrost.polyplus.client.bedrock.BedrockConstants
import org.polyfrost.polyplus.client.bedrock.animation.BedrockAnimation
import org.polyfrost.polyplus.client.bedrock.geometry.BedrockGeometry
import org.polyfrost.polyplus.client.bedrock.geometry.PlayerModelBone
import org.polyfrost.polyplus.client.bedrock.playback.AnimationSampler
import org.polyfrost.polyplus.client.bedrock.playback.BoneTransform
import org.polyfrost.polyplus.client.render.PlayerRenderContext

/**
 * A whole skeleton an emote's clips pose. The player model is six parts, but an
 * emote file rigs the body as `root -> body_orbit -> body_wrap -> body -> head`,
 * so a part's pose is its bone's transform with every parent's included.
 * <p>
 * Lengths are model units (1/16 block), origin at the top of the body, y down, as
 * the game's player model has them.
 */
class EmoteRig private constructor(private val bones: List<Bone>) {

    /** how many bones the rig has */
    val boneCount: Int get() = bones.size

    private class Bone(
        val name: String,
        /** the player part this bone is, or null while it only carries other bones */
        val part: PlayerModelBone?,
        /** index of the parent in [bones], -1 for a root */
        val parent: Int,
        /** the bone's pivot at rest */
        val pivot: Vector3f,
        /** the pivot relative to the parent's */
        val restPosition: Vector3f,
        val restRotation: Vector3f,
        /** a bone that carries something drawn of its own, a prop the emote holds */
        val prop: Boolean = false,
    ) {
        /** bone space to model space, for the pose being evaluated */
        val chain = Matrix4f()
    }

    /** poses [animation] at [timeTicks] and gives each body part its place in the model */
    fun pose(
        animation: BedrockAnimation,
        timeTicks: Float,
        renderContext: PlayerRenderContext?,
        molangVariables: MutableMap<String, Float>,
    ): Map<String, BoneTransform> {
        val channels = AnimationSampler.sample(animation, timeTicks, renderContext, molangVariables)
        val identity = Matrix4f()
        val local = Matrix4f()
        for (bone in bones) {
            val channel = channels[bone.name]
            val position = channel?.position
            val rotation = channel?.rotation
            val scale = channel?.scale
            local.translation(
                bone.restPosition.x + (position?.x ?: 0f),
                bone.restPosition.y - (position?.y ?: 0f),
                bone.restPosition.z + (position?.z ?: 0f),
            ).rotate(
                Quaternionf().rotationZYX(
                    bone.restRotation.z + (rotation?.z ?: 0f),
                    bone.restRotation.y + (rotation?.y ?: 0f),
                    bone.restRotation.x + (rotation?.x ?: 0f),
                ),
            )
            if (scale != null && (scale.x != 1f || scale.y != 1f || scale.z != 1f)) local.scale(scale.x, scale.y, scale.z)
            bone.chain.set(if (bone.parent < 0) identity else bones[bone.parent].chain).mul(local)
        }

        // a part the rig has no bone for is still put back into its standing pose
        val out = LinkedHashMap<String, BoneTransform>()
        for (part in POSED) out[part.serializedName] = BoneTransform()
        val linear = Matrix3f()
        val offset = Vector3f()
        for (bone in bones) {
            val part = bone.part ?: continue
            // a resting point of the part ends up where the bone's chain moves it
            val rest = bone.chain.get3x3(linear)
                .transform(offset.set(REST_PIVOT.getValue(part)).sub(bone.pivot))
                .add(bone.chain.m30(), bone.chain.m31(), bone.chain.m32())
            val d = decompose(linear)
            // the player model applies a part's rotation and scale to its own resting pose
            out[part.serializedName] = BoneTransform(
                position = Vector3f(rest.x - REST_PIVOT.getValue(part).x, REST_PIVOT.getValue(part).y - rest.y, rest.z - REST_PIVOT.getValue(part).z),
                rotation = Vector3f(d[0], d[1], d[2]),
                scale = Vector3f(d[3], d[4], d[5]),
            )
        }
        // each prop where its chain puts it, for [props]'s loose bones; y goes down the other way there
        for (bone in bones) {
            if (!bone.prop) continue
            val d = decompose(bone.chain.get3x3(linear))
            out[PROP + bone.name] = BoneTransform(
                position = Vector3f(bone.chain.m30(), -bone.chain.m31(), bone.chain.m32()),
                rotation = Vector3f(d[0], d[1], d[2]),
                scale = Vector3f(d[3], d[4], d[5]),
            )
        }
        return out
    }

    companion object {
        private val POSED = listOf(
            PlayerModelBone.HEAD, PlayerModelBone.BODY,
            PlayerModelBone.RIGHT_ARM, PlayerModelBone.LEFT_ARM,
            PlayerModelBone.RIGHT_LEG, PlayerModelBone.LEFT_LEG,
        )

        /** where each part turns, in model units */
        private val REST_PIVOT = mapOf(
            PlayerModelBone.HEAD to Vector3f(0f, 0f, 0f),
            PlayerModelBone.BODY to Vector3f(0f, 0f, 0f),
            PlayerModelBone.RIGHT_ARM to Vector3f(-5f, 2f, 0f),
            PlayerModelBone.LEFT_ARM to Vector3f(5f, 2f, 0f),
            PlayerModelBone.RIGHT_LEG to Vector3f(-1.9f, 12f, 0f),
            PlayerModelBone.LEFT_LEG to Vector3f(1.9f, 12f, 0f),
        )

        /**
         * The rig of a geometry file. A bone whose parent is missing, or sits in a
         * parent cycle, is a root.
         *
         * @param partOf the player part a bone names, or null; bones in these files say `arm_left`
         */
        fun of(geometry: BedrockGeometry, partOf: (String) -> PlayerModelBone? = { PlayerModelBone.fromBedrockNameOrNull(it) }): EmoteRig {
            val byName = geometry.bones
            val pivots = HashMap<String, Vector3f>(byName.size)
            for (bone in byName.values) {
                pivots[bone.name] = Vector3f(bone.pivot.x, BedrockConstants.PLAYER_MODEL_HEIGHT - bone.pivot.y, bone.pivot.z)
            }

            val bones = ArrayList<Bone>(byName.size)
            val index = HashMap<String, Int>(byName.size)
            val pending = ArrayDeque(byName.values)
            var stalled = 0
            while (pending.isNotEmpty()) {
                val definition = pending.removeFirst()
                val parent = index[definition.parent]
                val orphan = definition.parent.isNotEmpty() && definition.parent !in byName
                if (parent == null && !orphan && stalled < byName.size) {
                    pending.addLast(definition)
                    stalled++
                    continue
                }
                stalled = 0
                val pivot = pivots.getValue(definition.name)
                val parentPivot = parent?.let { bones[it].pivot }
                val restPosition = if (parentPivot == null) pivot else Vector3f(pivot).sub(parentPivot)
                index[definition.name] = bones.size
                // `root` and `helmet` name player bones too, but not ones an emote poses
                bones += Bone(
                    definition.name,
                    partOf(definition.name)?.takeIf { it in POSED },
                    parent ?: -1,
                    pivot,
                    restPosition,
                    Vector3f(
                        Math.toRadians(definition.rotation.x.toDouble()).toFloat(),
                        Math.toRadians(definition.rotation.y.toDouble()).toFloat(),
                        Math.toRadians(definition.rotation.z.toDouble()).toFloat(),
                    ),
                    prop = definition.cubes.isNotEmpty() && partOf(definition.name) == null,
                )
            }
            return EmoteRig(bones)
        }

        /**
         * rotation and scale of a matrix of the form rotation * scale, as the player model
         * takes them: Z-Y-X angles and one scale per axis. An axis flattened to nothing
         * keeps scale 0 and gets an arbitrary, finite rotation.
         * <p>
         * The angles are worked out here rather than asked of JOML: at a Y turn of exactly
         * +-90 degrees (a body bent level, an arm straight out) its answer is a different rotation.
         * Elements are named as JOML does, m&lt;column&gt;&lt;row&gt;.
         */
        private fun decompose(m: Matrix3f): FloatArray {
            fun length(column: Int): Float {
                val a = m.get(column, 0)
                val b = m.get(column, 1)
                val c = m.get(column, 2)
                return kotlin.math.sqrt(a * a + b * b + c * c)
            }

            val scales = FloatArray(3) { length(it) }
            val rotation = Matrix3f()
            for (column in 0..2) {
                val l = length(column)
                for (row in 0..2) {
                    val v = m.get(column, row) / maxOf(l, 1e-6f)
                    rotation.set(
                        column, row,
                        if (!v.isFinite() || l < 1e-6f) {
                            if (column == row) 1f else 0f
                        } else {
                            v
                        },
                    )
                }
            }

            // R = Rz(gamma) * Ry(beta) * Rx(alpha)
            val sinBeta = (-rotation.m02()).coerceIn(-1f, 1f)
            val beta = kotlin.math.asin(sinBeta)
            val (alpha, gamma) = if (kotlin.math.abs(sinBeta) < LOCKED) {
                kotlin.math.atan2(rotation.m12(), rotation.m22()) to kotlin.math.atan2(rotation.m01(), rotation.m00())
            } else if (sinBeta > 0f) {
                // only alpha - gamma is determined; all of it goes into alpha
                kotlin.math.atan2(rotation.m10(), rotation.m20()) to 0f
            } else {
                kotlin.math.atan2(-rotation.m10(), -rotation.m20()) to 0f
            }
            return floatArrayOf(alpha, beta, gamma, scales[0], scales[1], scales[2])
        }

        /** what a prop bone's place is called in [pose]'s answer, so it never reads as a player part */
        const val PROP = "prop:"

        /**
         * The props of an emote's rig: every bone that draws something, unparented and unturned,
         * named as [pose] names their places. Null when the rig draws nothing.
         */
        fun props(geometry: BedrockGeometry, partOf: (String) -> PlayerModelBone? = { PlayerModelBone.fromBedrockNameOrNull(it) }): BedrockGeometry? {
            val bones = geometry.bones.values
                .filter { it.cubes.isNotEmpty() && partOf(it.name) == null }
                .associate { PROP + it.name to it.copy(name = PROP + it.name, parent = "", rotation = Vector3f()) }
            return if (bones.isEmpty()) null else geometry.copy(bones = bones)
        }

        /** a Y turn this close to +-90 degrees has its other two angles tangled */
        private const val LOCKED = 1f - 1e-6f
    }
}
