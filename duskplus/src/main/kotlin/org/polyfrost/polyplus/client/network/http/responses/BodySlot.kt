package org.polyfrost.polyplus.client.network.http.responses

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable

@Serializable(with = BodySlot.Serializer::class)
enum class BodySlot(val serializedName: String, val displayName: String) {
    Hat("hat", "Hats"),
    Glasses("glasses", "Face"),
    Backpack("backpack", "Back"),
    Cape("cape", "Cape"),
    Wings("wings", "Wings"),
    Shoulder("shoulder", "Shoulder"),
    LeftHand("left_hand", "Left Hand"),
    RightHand("right_hand", "Right Hand"),
    Boots("boots", "Feet"),
    Aura("aura", "Aura"),
    Pet("pet", "Pet"),
    // slots of a local catalog: one item each, drawn on the player like any other attached cosmetic
    Head("head", "Head"),
    Ears("ears", "Ears"),
    Face("face", "Face"),
    Accessory("accessory", "Accessories"),
    Top("top", "Tops"),
    Arms("arms", "Arms"),
    Pants("pants", "Legs"),
    Shoes("shoes", "Shoes"),
    FullBody("full_body", "Full body"),
    Back("back", "Back"),
    Shoulders("shoulders", "Shoulders"),
    WornPet("companion", "Pets"),
    Effect("effect", "Effects"),
    CapeModel("cape_model", "Cape models"),
    Unknown("unknown", "Unknown");

    fun cosmeticType(): CosmeticType = when (this) {
        Cape -> CosmeticType.Cape
        Backpack -> CosmeticType.Backpack
        Glasses -> CosmeticType.Glasses
        Wings -> CosmeticType.Wings
        LeftHand, RightHand -> CosmeticType.Glove
        Hat -> CosmeticType.Hat
        Aura -> CosmeticType.Aura
        Boots -> CosmeticType.Boots
        Shoulder -> CosmeticType.Shoulder
        Pet -> CosmeticType.Pet
        Head -> CosmeticType.Head
        Ears -> CosmeticType.Ears
        Face -> CosmeticType.Face
        Accessory -> CosmeticType.Accessory
        Top -> CosmeticType.Top
        Arms -> CosmeticType.Arms
        Pants -> CosmeticType.Pants
        Shoes -> CosmeticType.Shoes
        FullBody -> CosmeticType.FullBody
        Back -> CosmeticType.Back
        Shoulders -> CosmeticType.Shoulders
        WornPet -> CosmeticType.WornPet
        Effect -> CosmeticType.Effect
        CapeModel -> CosmeticType.CapeModel
        Unknown -> CosmeticType.Unknown
    }

    companion object {
        val equippableSlots: List<BodySlot> = entries - Unknown

        fun isEquippableSlot(slot: BodySlot): Boolean = slot in equippableSlots
    }

    internal object Serializer : KSerializer<BodySlot> by ApiEnumSerializer(
        "BodySlot",
        BodySlot.entries,
        Unknown,
        BodySlot::serializedName,
    )
}
