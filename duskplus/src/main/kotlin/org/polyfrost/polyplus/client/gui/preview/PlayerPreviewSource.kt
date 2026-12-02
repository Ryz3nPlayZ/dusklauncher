package org.polyfrost.polyplus.client.gui.preview

import net.minecraft.resources.Identifier
import org.joml.Vector3fc
import org.polyfrost.polyplus.client.cosmetics.CosmeticEquipment
import org.polyfrost.polyplus.client.cosmetics.PetDefinition
import org.polyfrost.polyplus.client.emotes.Emote

sealed interface PlayerPreviewSource {
    data object LocalLive : PlayerPreviewSource

    data class Override(
        val equipment: CosmeticEquipment,
        val pet: PetDefinition? = null,
        val capeCosmeticId: Int? = null,
        val mojangCape: Identifier? = null,
        val skin: PreviewSkin? = null,
        val tint: PreviewTint? = null,
        val emoteStill: EmoteStill? = null,
    ) : PlayerPreviewSource
}

data class PreviewSkin(val texture: Identifier, val slim: Boolean)

/** one frame of an emote, [atMs] into it */
data class EmoteStill(val emote: Emote, val atMs: Long)

data class PreviewTint(val particleColor: Int?)

class PreviewLights(val key: Vector3fc, val fill: Vector3fc)
