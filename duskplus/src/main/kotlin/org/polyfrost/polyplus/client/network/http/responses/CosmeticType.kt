package org.polyfrost.polyplus.client.network.http.responses

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable

@Serializable(with = CosmeticType.Serializer::class)
enum class CosmeticType(val serializedName: String, val displayName: String) {
    Hat("hat", "Hats"),
    Glasses("glasses", "Face"),
    Backpack("backpack", "Back"),
    Cape("cape", "Capes"),
    Wings("wings", "Wings"),
    Shoulder("shoulder", "Shoulders"),
    Glove("glove", "Gloves"),
    Boots("boots", "Feet"),
    Aura("aura", "Aura"),
    Pet("pet", "Pet"),
    // types of a local catalog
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
    Emote("emote", "Emote"),
    Unknown("unknown", "Unknown");

    val searchTerms: List<String>
        get() = when (this) {
            Hat -> listOf(displayName, "Hat")
            Glasses -> listOf(displayName, "Glasses")
            Backpack -> listOf(displayName, "Backpack")
            Boots -> listOf(displayName, "Boots")
            else -> listOf(displayName)
        }

    fun defaultSlot(): BodySlot? = when (this) {
        Cape -> BodySlot.Cape
        Backpack -> BodySlot.Backpack
        Glasses -> BodySlot.Glasses
        Wings -> BodySlot.Wings
        Glove -> BodySlot.RightHand
        Hat -> BodySlot.Hat
        Aura -> BodySlot.Aura
        Boots -> BodySlot.Boots
        Shoulder -> BodySlot.Shoulder
        Pet -> BodySlot.Pet
        Head -> BodySlot.Head
        Ears -> BodySlot.Ears
        Face -> BodySlot.Face
        Accessory -> BodySlot.Accessory
        Top -> BodySlot.Top
        Arms -> BodySlot.Arms
        Pants -> BodySlot.Pants
        Shoes -> BodySlot.Shoes
        FullBody -> BodySlot.FullBody
        Back -> BodySlot.Back
        Shoulders -> BodySlot.Shoulders
        WornPet -> BodySlot.WornPet
        Effect -> BodySlot.Effect
        CapeModel -> BodySlot.CapeModel
        Emote, Unknown -> null
    }

    internal object Serializer : KSerializer<CosmeticType> by ApiEnumSerializer(
        "CosmeticType",
        CosmeticType.entries,
        Unknown,
        CosmeticType::serializedName,
    )
}
