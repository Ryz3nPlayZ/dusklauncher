package org.polyfrost.polyplus.client.cosmetics.local

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.polyfrost.polyplus.client.utils.runSuspendCatching
import net.minecraft.resources.Identifier
import org.apache.logging.log4j.LogManager
import org.polyfrost.polyplus.PolyPlusConstants
import org.polyfrost.polyplus.client.PolyPlusClient
import org.polyfrost.polyplus.client.bedrock.BedrockConstants
import org.polyfrost.polyplus.client.bedrock.animation.BedrockAnimation
import org.polyfrost.polyplus.client.bedrock.animation.BedrockAnimationParser
import org.polyfrost.polyplus.client.bedrock.animation.LoopMode
import org.polyfrost.polyplus.client.bedrock.geometry.BedrockGeometryParser
import org.polyfrost.polyplus.client.bedrock.geometry.PlayerModelBone
import org.polyfrost.polyplus.client.bedrock.model.BedrockEffectModel
import org.polyfrost.polyplus.client.cosmetics.CosmeticAssetCache
import org.polyfrost.polyplus.client.cosmetics.CosmeticCatalog
import org.polyfrost.polyplus.client.cosmetics.CosmeticLoadProgress
import org.polyfrost.polyplus.client.cosmetics.CosmeticService
import org.polyfrost.polyplus.client.bedrock.render.BedrockBoneRenderer
import org.polyfrost.polyplus.client.dusk.DuskBridge
import org.polyfrost.polyplus.client.emotes.Emote
import org.polyfrost.polyplus.client.emotes.effects.EmoteEffect
import org.polyfrost.polyplus.client.emotes.rig.EmoteRig
import org.polyfrost.polyplus.privacy.PrivacyConsent
import org.polyfrost.polyplus.client.cosmetics.assets.RemoteTextures
import org.polyfrost.polyplus.client.cosmetics.assets.DiskAssetReader
import org.polyfrost.polyplus.client.cosmetics.runtime.AttachedCosmetic
import org.polyfrost.polyplus.client.network.http.responses.BodySlot
import org.polyfrost.polyplus.client.network.http.responses.CosmeticDefinition
import org.polyfrost.polyplus.client.network.http.responses.CosmeticType
import org.polyfrost.polyplus.client.network.http.responses.EquippedCosmetics
import org.polyfrost.polyplus.client.utils.ClientPlatform
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/**
 * The catalog read from a folder in the game directory. Nothing of it is
 * downloaded or shipped: its cosmetics are owned outright, worn and drawn like
 * any other, its emotes are played from here, and all of it is seen only by this player.
 */
internal object LocalCatalog {
    /** definition ids of local cosmetics run from here; their group ids from [GROUP_BASE] */
    const val ID_BASE = 1_000_000
    /** definition ids of local emotes run from here, well clear of the cosmetics */
    const val EMOTE_ID_BASE = 1_100_000
    private const val GROUP_BASE = 2_000_000
    /** DuskClient's accessories, clear of the catalog's own ids */
    private const val DUSK_ID_BASE = 1_090_000
    private const val DUSK_GROUP_BASE = 2_090_000
    /** DuskClient's bundled capes */
    private const val DUSK_CAPE_ID_BASE = 1_095_000
    private const val DUSK_CAPE_GROUP_BASE = 2_095_000
    private const val LOCAL_HASH = "local"
    private const val FOLDER = "essential/cosmetics"
    private const val EQUIP_FILE = "config/essentialcosmetic.json"
    /** the launcher's and DuskClient's shared loadout; read once to carry what is worn over */
    private const val DUSK_LOADOUT_FILE = "config/duskclient.json"
    /** the equip file's marker that [carryDuskLoadout] has run; a slot name nothing wears */
    private const val DUSK_CARRIED_SLOT = "dusk:carried"
    /** which definition id each emote was given */
    private const val EMOTE_LEDGER_FILE = "config/polyplus-local-emotes.json"

    /** frames of an animated texture, a strip stacked downwards */
    const val FRAMES_PER_SECOND = 7

    private val LOGGER = LogManager.getLogger("dusk/localcatalog")

    /** slot folder -> the slot the wardrobe knows it by. A folder not listed holds nothing worn on the body. */
    val SLOTS: Map<String, BodySlot> = mapOf(
        "hat" to BodySlot.Hat,
        "head" to BodySlot.Head,
        "ears" to BodySlot.Ears,
        "face" to BodySlot.Face,
        "accessory" to BodySlot.Accessory,
        "top" to BodySlot.Top,
        "arms" to BodySlot.Arms,
        "pants" to BodySlot.Pants,
        "shoes" to BodySlot.Shoes,
        "full_body" to BodySlot.FullBody,
        "back" to BodySlot.Back,
        "shoulders" to BodySlot.Shoulders,
        "wings" to BodySlot.Wings,
        "pet" to BodySlot.WornPet,
        "effect" to BodySlot.Effect,
        "cape" to BodySlot.CapeModel,
        DuskCapes.SLOT_KEY to BodySlot.Cape,
    )

    /** slots only a local cosmetic is ever worn in */
    private val OWN_SLOTS: Set<BodySlot> = SLOTS.values.toSet() - BodySlot.Hat - BodySlot.Wings - BodySlot.Cape

    private val scanMutex = Mutex()
    private val syncMutex = Mutex()

    @Volatile
    private var cosmetics: List<LocalCosmetic> = emptyList()

    @Volatile
    private var emotes: List<LocalEmote> = emptyList()

    @Volatile
    private var ready = false

    /** changes whenever a scan finishes, so a screen can wait for one */
    var version by mutableIntStateOf(0)
        private set

    @Volatile
    var failure: String? = null
        private set

    private val byKey = ConcurrentHashMap<String, LocalCosmetic>()
    private val byDefinition = ConcurrentHashMap<Int, Pair<LocalCosmetic, LocalLook>>()
    private val emoteById = ConcurrentHashMap<Int, LocalEmote>()

    val isReady: Boolean get() = ready

    val isEmpty: Boolean get() = cosmetics.isEmpty() && emotes.isEmpty()

    fun items(): List<LocalCosmetic> = cosmetics

    /** the folder a local cape is loaded from, or null when the id is not a cape of this catalog */
    fun capeDir(id: Int): Path? = DuskCapes.dir(id)

    fun isLocal(id: Int): Boolean = id >= ID_BASE && id < GROUP_BASE

    fun isOwnSlot(slot: BodySlot): Boolean = slot in OWN_SLOTS

    /** the slot's folder name in the catalog, which is also how the equip file names it */
    fun slotKeyOf(slot: BodySlot): String? = SLOTS.entries.firstOrNull { it.value == slot }?.key

    fun find(id: Int): Pair<LocalCosmetic, LocalLook>? = byDefinition[id]

    fun find(key: String): LocalCosmetic? =
        // keys are folder names, any case; the equip file writes them uppercased
        byKey[key] ?: byKey.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value

    fun findEmote(id: Int): LocalEmote? = emoteById[id]

    /** the category an emote is listed under, and where that category comes in the listing */
    fun emoteCategory(id: Int): LocalCategory? = emoteById[id]?.category

    fun folder(): Path = File(FOLDER).toPath()

    private fun equipsFile(): Path = File(EQUIP_FILE).toPath()

    private fun emoteLedgerFile(): Path = File(EMOTE_LEDGER_FILE).toPath()

    /** Reads the folder in the background. Safe to call more than once. */
    fun start() {
        PolyPlusClient.SCOPE.launch { rescan() }
    }

    suspend fun rescan() = scanMutex.withLock {
        try {
            val scan = withContext(Dispatchers.IO) { LocalCatalogFiles.scan(folder(), SLOTS.keys, GROUP_BASE, ID_BASE) }
            val catalogEmotes = withContext(Dispatchers.IO) { LocalEmoteFiles.scan(folder()) }
            // DuskClient's emotes folder, played by the same engine
            val duskEmotes = withContext(Dispatchers.IO) { DuskEmotes.scan(File(DuskEmotes.FOLDER).toPath()) }
            val emoteScan = LocalEmoteScan(catalogEmotes.emotes + duskEmotes.emotes, catalogEmotes.skipped + duskEmotes.skipped)
            // DuskClient's bundled accessories, worn from the same rack
            val dusk = withContext(Dispatchers.IO) { DuskAccessories.scan(DUSK_GROUP_BASE, DUSK_ID_BASE) }
            val duskCapes = withContext(Dispatchers.IO) { DuskCapes.scan(DUSK_CAPE_GROUP_BASE, DUSK_CAPE_ID_BASE) }
            val all = scan.cosmetics + dusk + duskCapes
            byKey.clear()
            byDefinition.clear()
            for (cosmetic in all) {
                byKey[cosmetic.key] = cosmetic
                for (look in cosmetic.looks) {
                    for (id in cosmetic.definitions[look.label].orEmpty().values) byDefinition[id] = cosmetic to look
                }
            }
            emoteById.clear()
            // ids are handed out once per emote and kept, so the emote wheel's slots still name what they did
            val ids = withContext(Dispatchers.IO) {
                LocalEmoteFiles.assignIds(emoteLedgerFile(), emoteScan.emotes.map { it.key }, EMOTE_ID_BASE)
            }
            for (emote in emoteScan.emotes) ids[emote.key]?.let { emoteById[it] = emote }
            cosmetics = all
            emotes = emoteScan.emotes
            // queued before reapply's work, so what it puts on is read from the files as they are now
            ClientPlatform.runOnMain { CosmeticAssetCache.forgetLocal { find(it) != null || emoteById.containsKey(it) } }
            ready = true
            failure = null
            LOGGER.info(
                "Local catalog: {} cosmetic(s) across {} slot(s) and {} emote(s) in {}",
                scan.cosmetics.size, scan.cosmetics.map { it.slotKey }.distinct().size, emoteScan.emotes.size, folder().toAbsolutePath(),
            )
            if (dusk.isNotEmpty()) LOGGER.info("Local catalog: {} DuskClient accessory item(s), {} cape(s)", dusk.size, duskCapes.size)
            if (scan.skipped.isNotEmpty()) LOGGER.info("Local catalog: {} folder(s) with nothing to draw: {}", scan.skipped.size, scan.skipped)
            if (emoteScan.skipped.isNotEmpty()) LOGGER.info("Local catalog: {} emote folder(s) not read: {}", emoteScan.skipped.size, emoteScan.skipped)
            version++
            withContext(Dispatchers.IO) { carryDuskLoadout() }
            reapply()
            // the first sync may have run before the folder was read; what the file says still has to go on
            runSuspendCatching { CosmeticService.syncLocalActive() }.onFailure { LOGGER.warn("Could not put the local catalog on", it) }
            PolyPlusClient.SCOPE.launch { syncLoadout(pull = true) }
            // with online services off nothing else ever tells a screen the catalog is in
            if (!PrivacyConsent.allowsOnlineServices()) CosmeticLoadProgress.markLoaded()
        } catch (e: Exception) {
            failure = e.message ?: e.javaClass.simpleName
            LOGGER.error("Could not read the local catalog in {}", folder(), e)
        }
    }

    /**
     * Puts the scanned cosmetics back into the catalog and what the equip file
     * says back on. For after a reset, a world load, or a change of skin model.
     */
    suspend fun reapply() {
        if (!ready) return
        val saved = withContext(Dispatchers.IO) { LocalCatalogFiles.readEquips(equipsFile()) }
        ClientPlatform.runOnMain {
            register()
            CosmeticCatalog.setLocalEquipped(equippedFrom(saved))
        }
    }

    /**
     * Wears what the launcher put in duskclient.json's loadout, once, so handing the wardrobe
     * to this rack loses nothing. After it the rack owns what is worn: removing an item there
     * stays removed even though the launcher rewrites the file each launch.
     */
    private fun carryDuskLoadout() {
        val file = equipsFile()
        val saved = LocalCatalogFiles.readEquips(file)
        if (DUSK_CARRIED_SLOT in saved.bySlot) return
        val loadout = runCatching {
            val f = File(DUSK_LOADOUT_FILE)
            if (!f.isFile) return
            JsonParser.parseString(f.readText()).asJsonObject
                .getAsJsonObject("cosmetics")?.getAsJsonObject("loadout")
        }.getOrNull()
        var out = saved
        loadout?.get("cape")?.takeIf { it.isJsonPrimitive && it.asInt >= 0 }?.let {
            byKey["duskclient_cape_${it.asInt}"]?.let { c ->
                out = LocalCatalogFiles.apply(out, LocalChange(c.slotKey, c.key), ::find)
            }
        }
        loadout?.get("accessories")?.takeIf { it.isJsonArray }?.asJsonArray?.forEach { e ->
            if (e.isJsonPrimitive) byKey["duskclient_${e.asInt}"]?.let { c ->
                out = LocalCatalogFiles.apply(out, LocalChange(c.slotKey, c.key), ::find)
            }
        }
        // a marker "slot" nothing wears; equippedFrom skips slots the rack does not know
        LocalCatalogFiles.writeEquips(file, out.copy(bySlot = out.bySlot + (DUSK_CARRIED_SLOT to "true")))
    }

    private fun register() {
        val definitions = ArrayList<CosmeticDefinition>()
        for (cosmetic in cosmetics) {
            val slot = SLOTS[cosmetic.slotKey] ?: continue
            for (look in cosmetic.looks) {
                for ((model, id) in cosmetic.definitions[look.label].orEmpty()) {
                    definitions += CosmeticDefinition(
                        id = id,
                        type = slot.cosmeticType(),
                        name = cosmetic.name,
                        url = null,
                        hash = LOCAL_HASH,
                        allowedSlots = listOf(slot),
                        groupId = cosmetic.groupId,
                        groupName = cosmetic.name,
                        variantName = look.label,
                        model = model,
                    )
                }
            }
        }
        CosmeticCatalog.registerLocal(definitions)
        CosmeticCatalog.registerLocalEmotes(
            emoteById.map { (id, emote) ->
                CosmeticDefinition(
                    id = id,
                    type = CosmeticType.Emote,
                    name = emote.name,
                    url = null,
                    hash = LOCAL_HASH,
                    groupId = id,
                    groupName = emote.name,
                    variantName = emote.name,
                )
            },
        )
    }

    /** what the equip file says, as the definition ids the catalog draws by */
    private fun equippedFrom(saved: LocalSavedEquips): EquippedCosmetics {
        val model = if (ClientPlatform.localSkinSlim()) LocalCatalogFiles.SLIM else LocalCatalogFiles.WIDE
        val equipped = LinkedHashMap<BodySlot, Int>()
        for ((slotKey, key) in saved.bySlot) {
            val slot = SLOTS[slotKey.lowercase()] ?: continue
            val cosmetic = find(key) ?: continue
            val id = cosmetic.definitionId(saved.looks[key.uppercase()], model) ?: continue
            equipped[slot] = id
        }
        return EquippedCosmetics(equipped)
    }

    /** the change in the equip file that wears (or, already worn, removes) a definition */
    fun changeFor(id: Int, worn: Boolean): LocalChange? {
        val (cosmetic, look) = find(id) ?: return null
        return if (worn) LocalChange(cosmetic.slotKey, cosmetic.key, look.label) else LocalChange(cosmetic.slotKey, null)
    }

    /**
     * Wears or removes a local cosmetic. The equip file changes first, then what is drawn.
     * Must be followed by [org.polyfrost.polyplus.client.cosmetics.CosmeticService.syncLocalActive].
     */
    suspend fun apply(changes: Collection<LocalChange>): Result<Unit> {
        val file = equipsFile()
        return withContext(Dispatchers.IO) {
            runCatching {
                val before = LocalCatalogFiles.readEquips(file)
                var saved = before
                for (change in changes) saved = LocalCatalogFiles.apply(saved, change) { find(it) }
                LocalCatalogFiles.writeEquips(file, saved)
                for ((slot, was) in before.bySlot) if (saved.bySlot[slot] != was) LOGGER.info("Local catalog: {} comes off ({})", was, slot)
                for ((slot, now) in saved.bySlot) if (before.bySlot[slot] != now) LOGGER.info("Local catalog: wearing {} in {}", now, slot)
                ClientPlatform.runOnMain { CosmeticCatalog.setLocalEquipped(equippedFrom(saved)) }
                PolyPlusClient.SCOPE.launch { syncLoadout(pull = false) }
                Unit
            }.onFailure { LOGGER.error("Could not change what is worn", it) }
        }
    }

    /**
     * Keeps what is worn the same as the Dusk service's loadout, the one the launcher and every
     * game share. A pull (at start) wears the service's loadout; a push (after a change) sends
     * what is worn. A loadout no game has pushed yet has no `models`: the rack's items then go up.
     * shortcut: a change whose push failed is overwritten by the next start's pull; keep a dirty mark if that bites.
     */
    private suspend fun syncLoadout(pull: Boolean) = syncMutex.withLock {
        if (!DuskBridge.available || !PrivacyConsent.allowsOnlineServices()) return@withLock
        runSuspendCatching {
            val me = DuskBridge.obj("GET", "/v1/me")
            val loadout = me.get("loadout") as? JsonObject ?: JsonObject()
            val file = equipsFile()
            if (pull) {
                val current = withContext(Dispatchers.IO) { LocalCatalogFiles.readEquips(file) }
                val wanted = LocalCatalogFiles.fromLoadout(loadout, current) { find(it) }
                if (wanted != current) {
                    withContext(Dispatchers.IO) { LocalCatalogFiles.writeEquips(file, wanted) }
                    LOGGER.info("Local catalog: wearing the Dusk loadout")
                    reapply()
                    CosmeticService.syncLocalActive()
                }
                if (loadout.has("models")) return@runSuspendCatching
            }
            val owned = (me.get("owned") as? JsonArray)?.mapNotNull { e -> e.takeIf { it.isJsonPrimitive }?.asInt }.orEmpty().toSet()
            val saved = withContext(Dispatchers.IO) { LocalCatalogFiles.readEquips(file) }
            DuskBridge.publishLoadout(LocalCatalogFiles.toLoadout(saved, loadout, owned))
        }.onFailure { LOGGER.warn("Could not sync the loadout with Dusk", it) }
    }

    /** the PNG a definition draws with, for swatches */
    fun textureFile(id: Int): File? = find(id)?.second?.texture?.takeIf { Files.isRegularFile(it) }?.toFile()

    /** Builds what the engine draws for one definition, or null if it cannot. */
    fun load(id: Int): AttachedCosmetic? {
        val (cosmetic, look) = find(id) ?: return null
        val slot = SLOTS[cosmetic.slotKey] ?: return null
        val slim = CosmeticCatalog.getCosmeticDefinition(id)?.model == LocalCatalogFiles.SLIM
        if (DuskAccessories.owns(cosmetic)) return DuskAccessories.load(id, cosmetic, look, slot, slim)
        val modelFile = cosmetic.folder.resolve("${cosmetic.key}.geometry.${if (slim) "alex" else "steve"}.json")
        if (!Files.isRegularFile(modelFile) || !Files.isRegularFile(look.texture)) return null

        val geometry = Files.newInputStream(modelFile).use(BedrockGeometryParser::parse)
        val (width, height) = DiskAssetReader.pngSize(look.texture) ?: return null
        // a strip of frames is as wide as one frame and a whole number of them tall
        val frameHeight = geometry.description.textureHeight
        val frames = if (frameHeight > 0 && height % frameHeight == 0 && height / frameHeight > 1) height / frameHeight else 1
        // UVs are counted in texels of one frame; the engine steps down the strip itself
        val sized = geometry.copy(
            description = geometry.description.copy(textureWidth = width, textureHeight = if (frames > 1) frameHeight else height),
        )
        val adapted = LocalGeometry.adapt(sized, inflateFor(cosmetic.slotKey))
        val textureId = Identifier.fromNamespaceAndPath(PolyPlusConstants.ID, "local/$id/texture")
        val model = BedrockEffectModel.build(adapted.geometry, LocalGeometry.PLAYER)
        val (bones, quads) = size(model)
        LOGGER.info(
            "Local cosmetic loaded: {} ({}, {}): {} bone(s), {} quad(s), {} texture frame(s)",
            cosmetic.key, look.label, if (slim) "slim" else "wide", bones, quads, frames,
        )
        return AttachedCosmetic(
            id = Identifier.fromNamespaceAndPath(PolyPlusConstants.ID, "local/$id/attached"),
            slot = slot,
            texture = RemoteTextures.register(textureId, look.texture),
            model = model,
            animation = idleAnimation(cosmetic, adapted.names),
            textureFrameCount = frames,
            frameTicks = BedrockConstants.TICKS_PER_SECOND / FRAMES_PER_SECOND,
            localKey = cosmetic.key,
            // the rules name bones as the file does; the engine knows some of them by another name
            hidesBonesOf = cosmetic.rules.hiddenBonesOf.mapValues { (_, bones) -> bones.mapTo(HashSet()) { adapted.names[it] ?: it } },
        )
    }

    private fun size(model: BedrockEffectModel): Pair<Int, Int> {
        var bones = 0
        var quads = 0
        fun walk(bone: BedrockBoneRenderer) {
            bones++
            quads += bone.mesh.quads.size
            bone.children.forEach(::walk)
        }
        model.attachments.forEach { walk(it.rootBone) }
        return bones to quads
    }

    /** Builds what the emote player runs for one emote, or null if its files cannot be read. */
    fun loadEmote(id: Int): Emote? {
        val emote = emoteById[id] ?: return null
        val partOf = { name: String ->
            LocalGeometry.PART_BY_NAME[name]?.let(PlayerModelBone::fromBedrockNameOrNull)
                ?: PlayerModelBone.fromBedrockNameOrNull(name)
        }
        val built = LocalEmoteFiles.build(emote, id, partOf) ?: return null
        val effects = emoteProps(emote, id, partOf)
        LOGGER.info(
            "Local emote loaded: {} ({}): {} clip(s) [{}], {} rig bone(s), {} prop(s)",
            emote.key, emote.name, built.clips.size, built.clips.joinToString { it.animation.name }, built.rig?.boneCount,
            effects.sumOf { it.model.attachments.size },
        )
        return if (effects.isEmpty()) built else built.copy(effects = effects)
    }

    /** the things an emote holds (a cup, a coin), drawn where its rig puts them; textured from its own png */
    private fun emoteProps(emote: LocalEmote, id: Int, partOf: (String) -> PlayerModelBone?): List<EmoteEffect> {
        val texture = emote.folder.resolve("${emote.key}.texture.png")
        if (!Files.isRegularFile(texture)) return emptyList()
        val geometry = emote.rig ?: Files.newInputStream(emote.rigFile).use(BedrockGeometryParser::parse)
        val props = EmoteRig.props(geometry, partOf) ?: return emptyList()
        val (width, height) = DiskAssetReader.pngSize(texture) ?: return emptyList()
        val sized = props.copy(description = props.description.copy(textureWidth = width, textureHeight = height))
        val textureId = Identifier.fromNamespaceAndPath(PolyPlusConstants.ID, "local/$id/emote_texture")
        return listOf(EmoteEffect(RemoteTextures.register(textureId, texture), BedrockEffectModel.loose(sized)))
    }

    /**
     * The clip a cosmetic plays by default: its `.idle` one, else a looping one of
     * its own, else the first looping one, else the first. Clips that are triggered
     * by something else are left alone. Bones the adapter renamed answer to their new names.
     */
    private fun idleAnimation(cosmetic: LocalCosmetic, names: Map<String, String>): BedrockAnimation? {
        val file = cosmetic.folder.resolve("${cosmetic.key}.animations.json")
        if (!Files.isRegularFile(file)) return null
        val clips = try {
            Files.newInputStream(file).use(BedrockAnimationParser::parseStream).animations
        } catch (e: Exception) {
            LOGGER.warn("Local cosmetic {} has animations that could not be read", cosmetic.key, e)
            return null
        }
        var idle: BedrockAnimation? = null
        var own: BedrockAnimation? = null
        var looping: BedrockAnimation? = null
        var first: BedrockAnimation? = null
        val me = ".${cosmetic.key}."
        for (clip in clips.values) {
            if (first == null) first = clip
            if (clip.name.endsWith(".idle")) {
                idle = clip
                break
            }
            if (clip.name.contains("idle_special") || clip.name.contains(".emote_") ||
                clip.name.endsWith(".emitter") || clip.name.endsWith(".move") || clip.name.endsWith(".walk")
            ) {
                continue
            }
            if (own == null && clip.loop == LoopMode.LOOP && clip.name.lowercase().contains(me)) own = clip
            if (looping == null && clip.loop == LoopMode.LOOP) looping = clip
        }
        val best = idle ?: own ?: looping ?: first ?: return null
        return BedrockAnimation(
            best.name,
            best.lengthTicks,
            best.loop,
            best.initialize,
            best.preAnimation,
            best.boneAnimations.mapKeys { names[it.key] ?: it.key },
        )
    }

    /** each slot's cubes are grown by this much on top of their own inflate, so layers do not fight */
    private fun inflateFor(slotKey: String): Float = when (slotKey.uppercase()) {
        "PANTS" -> 0.01f
        "TOP", "HEAD", "FACE", "BACK" -> 0.02f
        "SKIRT" -> 0.03f
        "HAT", "FULL_BODY" -> 0.04f
        "ACCESSORY", "ARMS", "SHOES" -> 0.05f
        else -> 0.01f
    }
}
