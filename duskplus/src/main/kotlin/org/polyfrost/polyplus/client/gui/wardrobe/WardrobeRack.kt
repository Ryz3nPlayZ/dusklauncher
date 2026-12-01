@file:OptIn(ExperimentalOneConfigUiApi::class)

package org.polyfrost.polyplus.client.gui.wardrobe

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.OneConfigUI
import org.polyfrost.oneconfig.api.ui.v1.a11y.A11yRole
import org.polyfrost.oneconfig.api.ui.v1.a11y.Motion
import org.polyfrost.oneconfig.api.ui.v1.components.Chip
import org.polyfrost.oneconfig.api.ui.v1.components.ControlSize
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.IconButton
import org.polyfrost.oneconfig.api.ui.v1.components.SearchField
import org.polyfrost.oneconfig.api.ui.v1.components.SurfaceKind
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.components.oneConfigClickable
import org.polyfrost.oneconfig.api.ui.v1.components.themedSurface
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.polyplus.client.cosmetics.CosmeticCatalog
import org.polyfrost.polyplus.client.cosmetics.CosmeticEquipment
import org.polyfrost.polyplus.client.cosmetics.MojangCape
import org.polyfrost.polyplus.client.cosmetics.MojangCapeService
import org.polyfrost.polyplus.client.cosmetics.MojangCapeState
import org.polyfrost.polyplus.client.cosmetics.local.LocalCatalog
import org.polyfrost.polyplus.client.cosmetics.local.LocalCosmetic
import org.polyfrost.polyplus.client.emotes.EmoteWheels
import org.polyfrost.polyplus.client.gui.preview.PlayerPreview
import org.polyfrost.polyplus.client.gui.preview.PlayerPreviewRenderer
import org.polyfrost.polyplus.client.gui.preview.PlayerPreviewSource
import org.polyfrost.polyplus.client.gui.preview.PreviewRotation
import org.polyfrost.polyplus.client.network.http.responses.CosmeticType

// The wardrobe's Cosmetics and Emotes tabs: a big preview on the left that tries on whatever is hovered,
// and on the right one search over every slot, slot chips with counts, and the item grid. PolyPlus types and the local catalog's types share
// one rail, so a Dusk+ glove and a catalog arm piece sit in the same "Arms" row.

private val DRAWER_WIDTH = 340.dp
private val WARN = Color(0xFFF5C451)
private const val TURN_STEP_DEG = 45f
private const val MIN_ZOOM = 0.6f
private const val MAX_ZOOM = 2.4f
private val FULL_FRAMING = PreviewFraming(FRONT_YAW_DEG, 0.5f, 0.5f)

internal enum class RackGroup(val label: String) {
    Head("Head"),
    Body("Body"),
    Extras("Back and extras"),
}

internal enum class RackSlot(
    val label: String,
    val group: RackGroup,
    val types: Set<CosmeticType>,
    val framing: CosmeticType?,
    val place: String,
) {
    Hat("Hats", RackGroup.Head, setOf(CosmeticType.Hat), CosmeticType.Hat, "on the head"),
    Head("Hair and heads", RackGroup.Head, setOf(CosmeticType.Head), CosmeticType.Head, "on the head"),
    Ears("Ears and horns", RackGroup.Head, setOf(CosmeticType.Ears), CosmeticType.Ears, "on the head"),
    Face("Face", RackGroup.Head, setOf(CosmeticType.Face, CosmeticType.Glasses), CosmeticType.Face, "on the face"),
    Accessory("Accessories", RackGroup.Body, setOf(CosmeticType.Accessory), CosmeticType.Accessory, "as accessories"),
    Top("Tops", RackGroup.Body, setOf(CosmeticType.Top), CosmeticType.Top, "on the body"),
    Arms("Arms", RackGroup.Body, setOf(CosmeticType.Arms, CosmeticType.Glove), CosmeticType.Arms, "on the arms"),
    Legs("Legs", RackGroup.Body, setOf(CosmeticType.Pants), CosmeticType.Pants, "on the legs"),
    Shoes("Shoes", RackGroup.Body, setOf(CosmeticType.Shoes, CosmeticType.Boots), CosmeticType.Shoes, "on the feet"),
    FullBody("Full body", RackGroup.Body, setOf(CosmeticType.FullBody), null, "on the body"),
    Back("Back", RackGroup.Extras, setOf(CosmeticType.Back, CosmeticType.Backpack), CosmeticType.Back, "on the back"),
    Shoulders("Shoulders", RackGroup.Extras, setOf(CosmeticType.Shoulders, CosmeticType.Shoulder), CosmeticType.Shoulders, "on the shoulders"),
    Wings("Wings", RackGroup.Extras, setOf(CosmeticType.Wings), CosmeticType.Wings, "on the back"),
    Cape("Capes", RackGroup.Extras, setOf(CosmeticType.CapeModel, CosmeticType.Cape), CosmeticType.Cape, "on the back"),
    Pet("Pets", RackGroup.Extras, setOf(CosmeticType.WornPet, CosmeticType.Pet), null, "beside you"),
    Effect("Effects", RackGroup.Extras, setOf(CosmeticType.Effect, CosmeticType.Aura), null, "around you"),
    ;

    val previewFraming: PreviewFraming get() = framing?.let(::cosmeticPreviewFraming) ?: FULL_FRAMING

    companion object {
        fun of(type: CosmeticType): RackSlot? = entries.firstOrNull { type in it.types }
    }
}

private sealed interface RackEntry {
    val key: String
    val name: String
    val worn: Boolean
    val tag: String
    val slot: RackSlot?

    class Item(val item: CosmeticUiItem) : RackEntry {
        override val key = item.rackKey()
        override val name = item.name
        override val worn = item.equipped
        override val tag = if (item.isLocal()) "Catalog" else "Dusk+"
        override val slot = RackSlot.of(item.type)
    }

    class Mojang(val cape: MojangCape) : RackEntry {
        override val key = "mojang:${cape.id}"
        override val name = cape.name
        override val worn = cape.active
        override val tag = "Minecraft"
        override val slot = RackSlot.Cape
    }
}

/** True when both types sit in one rail slot (a catalog cape model and a Dusk+ cape both count as "Capes"). */
internal fun sameRackSlot(a: CosmeticType, b: CosmeticType?): Boolean {
    if (b == null) return false
    val slot = RackSlot.of(a) ?: return a == b
    return slot == RackSlot.of(b)
}

/** Takes off worn items in the cape slot whose type differs from [item]'s, so only one cape draws. */
internal fun clearOtherCapes(item: CosmeticUiItem, items: List<CosmeticUiItem>) {
    if (RackSlot.of(item.type) != RackSlot.Cape) return
    items.filter { it.equipped && it.type != item.type && RackSlot.of(it.type) == RackSlot.Cape }.forEach { unequip(it) {} }
}

private fun CosmeticUiItem.rackKey(): String = "${type.name}:$groupId"

internal fun CosmeticUiItem.isLocal(): Boolean = variants.any { LocalCatalog.isLocal(it.id) } || memberIds.any { LocalCatalog.isLocal(it) }

private fun CosmeticUiItem.localCosmetic(): LocalCosmetic? {
    val id = equippedVariantId ?: equippedCosmeticId ?: variants.firstOrNull()?.id ?: return null
    return LocalCatalog.find(id)?.first
}

private class AuraControls(val color: Int?, val onPreview: (Int) -> Unit, val onSelect: (Int?) -> Unit)

private class PendingWear(val key: String, val slot: RackSlot?, val before: Map<String, CosmeticUiItem>)

private fun mojangCapes(state: MojangCapeState): List<MojangCape> = (state as? MojangCapeState.Loaded)?.capes.orEmpty()

@Composable
internal fun WardrobeRack(
    items: List<CosmeticUiItem>,
    variantPicks: Map<Int, Int>,
    status: String?,
    polyPlusAvailable: Boolean,
    coverFor: (CosmeticUiItem) -> Int?,
    auraColor: Int?,
    onPreviewAuraColor: (Int) -> Unit,
    onSelectAuraColor: (Int?) -> Unit,
    onStatus: (String) -> Unit,
    onSelectVariant: (Int, Int) -> Unit,
    onEquip: (CosmeticUiItem) -> Unit,
    onConsent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val wearables = remember(items) { items.filter { it.owned && it.type != CosmeticType.Emote && RackSlot.of(it.type) != null } }
    val capes = mojangCapes(MojangCapeService.state)
    val bySlot = remember(wearables, capes) {
        RackSlot.entries.associateWith { slot ->
            val own = wearables.filter { RackSlot.of(it.type) == slot }.map { RackEntry.Item(it) }
            if (slot == RackSlot.Cape) own + capes.map { RackEntry.Mojang(it) } else own
        }.filterValues { it.isNotEmpty() }
    }
    var slot by remember { mutableStateOf<RackSlot?>(null) }
    val shownSlot = slot?.takeIf { it in bySlot } // null shows every slot
    var selectedKey by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<PendingWear?>(null) }

    // a wear lands a moment later; once it has, whatever it pushed out is named under the preview
    LaunchedEffect(items) {
        val wear = pending ?: return@LaunchedEffect
        val target = items.firstOrNull { it.rackKey() == wear.key } ?: return@LaunchedEffect
        if (!target.equipped) return@LaunchedEffect
        pending = null
        val nowWorn = items.filter { it.equipped }.map { it.rackKey() }.toSet()
        val gone = wear.before.filterKeys { it != wear.key && it !in nowWorn }.values
        note = gone.takeIf { it.isNotEmpty() }?.joinToString(" ") { old ->
            val oldSlot = RackSlot.of(old.type)
            when {
                wear.slot == RackSlot.Cape && oldSlot == RackSlot.Cape -> "Replaced ${old.name}: one cape at a time, the newest one wins."
                oldSlot == wear.slot -> "Replaced ${old.name} (a slot holds one item)."
                else -> "Took off ${old.name}, it can't be worn with ${target.name}."
            }
        }
    }

    fun wear(item: CosmeticUiItem) {
        val itemSlot = RackSlot.of(item.type)
        val before = items.filter { it.equipped }.associateBy { it.rackKey() }
        // catalog cape models and Dusk+ capes live in different slots in code, so the rack keeps one
        clearOtherCapes(item, items)
        pending = PendingWear(item.rackKey(), itemSlot, before)
        note = null
        onEquip(item)
    }

    fun takeOff(item: CosmeticUiItem) {
        pending = null
        note = null
        unequip(item, null, onStatus)
    }

    val rotation = remember { PreviewRotation(FRONT_YAW_DEG) }
    val all = remember(bySlot) { bySlot.values.flatten() }
    var hoverKey by remember { mutableStateOf<String?>(null) }
    val tryEntry = all.firstOrNull { it.key == (hoverKey ?: selectedKey) }
    val tryItem = (tryEntry as? RackEntry.Item)?.item
    // hovering or picking a tile puts it on the preview before it is worn
    val tryOn = rememberSelectionPreview(tryItem, tryItem?.let { selectedVariantId(it, variantPicks) }, (tryEntry as? RackEntry.Mojang)?.cape)
    val framingSlot = tryEntry?.slot ?: shownSlot
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!polyPlusAvailable) {
            ConsentNote("Dusk+ cosmetics need online services. Catalog items and Minecraft capes work without them.", onConsent)
        }
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(0.42f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PreviewStage(
                    rotation = rotation,
                    framing = framingSlot?.previewFraming ?: FULL_FRAMING,
                    title = tryEntry?.name ?: shownSlot?.label,
                    status = status,
                    source = tryOn?.source ?: PlayerPreviewSource.LocalLive,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
                WearingStrip(items, capes, note, onTakeOff = ::takeOff, onStatus = onStatus)
            }
            ItemBrowser(
                bySlot = bySlot,
                all = all,
                slot = shownSlot,
                onSlot = { slot = it; selectedKey = null },
                selectedKey = selectedKey,
                variantPicks = variantPicks,
                coverFor = coverFor,
                onSelect = { selectedKey = it.key },
                onHover = { key, on -> if (on) hoverKey = key else if (hoverKey == key) hoverKey = null },
                onWear = ::wear,
                onTakeOff = ::takeOff,
                onSelectVariant = onSelectVariant,
                onStatus = onStatus,
                aura = AuraControls(auraColor, onPreviewAuraColor, onSelectAuraColor),
                modifier = Modifier.weight(0.58f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun PreviewStage(
    rotation: PreviewRotation,
    framing: PreviewFraming,
    title: String?,
    status: String?,
    modifier: Modifier,
    source: PlayerPreviewSource = PlayerPreviewSource.LocalLive,
    hint: String = "Drag to turn, scroll to zoom",
) {
    val theme = OneConfigTheme.current
    val scope = rememberCoroutineScope()
    var zoom by remember { mutableFloatStateOf(1f) }
    var resets by remember { mutableIntStateOf(0) }
    val scale by animateFloatAsState(framing.modelScale * zoom, Motion.spec(tween(320)), label = "rack-scale")
    val anchor by animateFloatAsState(framing.verticalAnchor, Motion.spec(tween(320)), label = "rack-anchor")
    val showBack = framing.yawDeg == BACK_YAW_DEG
    LaunchedEffect(showBack, resets) {
        if (rotation.userRotated) return@LaunchedEffect
        turnTo(rotation, if (showBack) BACK_YAW_DEG else FRONT_YAW_DEG, resetPitch = true)
    }
    fun turn(by: Float) {
        rotation.userRotated = true
        scope.launch { turnTo(rotation, rotation.yaw + by, resetPitch = false) }
    }
    Box(
        modifier.themedSurface(SurfaceKind.Card, OneConfigTheme.shape(12.dp), glass = false)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type != PointerEventType.Scroll) continue
                        val dy = event.changes.firstOrNull()?.scrollDelta?.y?.coerceIn(-3f, 3f) ?: continue
                        if (dy == 0f) continue
                        zoom = (zoom * (1f - dy * 0.08f)).coerceIn(MIN_ZOOM, MAX_ZOOM)
                        rotation.userRotated = true
                        event.changes.forEach { it.consume() }
                    }
                }
            },
    ) {
        PlayerPreview(
            Modifier.fillMaxSize(),
            source = source,
            autoSpin = false,
            modelScale = scale,
            verticalAnchor = anchor,
            initialYaw = FRONT_YAW_DEG,
            live = true,
            rotation = rotation,
        )
        Column(Modifier.align(Alignment.TopStart).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            title?.let { Text(it, color = theme.textColor, style = theme.typography.body.copy(fontWeight = FontWeight.Medium)) }
            status?.let { Text(it, color = theme.textColorSecondary, style = theme.typography.small) }
        }
        ResetRotationButton(rotation) {
            zoom = 1f
            rotation.userRotated = false
            resets++
        }
        StageControls(hint, onTurn = ::turn)
    }
}

@Composable
private fun BoxScope.StageControls(hint: String, onTurn: (Float) -> Unit) {
    val theme = OneConfigTheme.current
    Row(
        Modifier.align(Alignment.BottomCenter).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IconButton("left-arrow", "Turn left", { onTurn(-TURN_STEP_DEG) }, size = ControlSize.Compact, tooltip = null, sound = null)
        Text(hint, color = theme.textColorSecondary, style = theme.typography.caption)
        IconButton("right-arrow", "Turn right", { onTurn(TURN_STEP_DEG) }, size = ControlSize.Compact, tooltip = null, sound = null)
    }
}

private suspend fun turnTo(rotation: PreviewRotation, target: Float, resetPitch: Boolean) {
    val startYaw = rotation.yaw
    val startPitch = rotation.pitch
    val delta = if (resetPitch) ((target - startYaw) % 360f + 540f) % 360f - 180f else target - startYaw
    animate(0f, 1f, animationSpec = Motion.spec(tween(300))) { progress, _ ->
        rotation.yaw = startYaw + delta * progress
        if (resetPitch) rotation.pitch = startPitch * (1f - progress)
    }
}

@Composable
private fun ItemBrowser(
    bySlot: Map<RackSlot, List<RackEntry>>,
    all: List<RackEntry>,
    slot: RackSlot?,
    onSlot: (RackSlot?) -> Unit,
    selectedKey: String?,
    variantPicks: Map<Int, Int>,
    coverFor: (CosmeticUiItem) -> Int?,
    onSelect: (RackEntry) -> Unit,
    onHover: (String, Boolean) -> Unit,
    onWear: (CosmeticUiItem) -> Unit,
    onTakeOff: (CosmeticUiItem) -> Unit,
    onSelectVariant: (Int, Int) -> Unit,
    onStatus: (String) -> Unit,
    aura: AuraControls,
    modifier: Modifier,
) {
    val theme = OneConfigTheme.current
    var query by remember { mutableStateOf("") }
    val pool = slot?.let { bySlot[it] } ?: all
    val shown = remember(pool, query) {
        val q = query.trim()
        if (q.isEmpty()) pool else pool.filter { it.name.contains(q, ignoreCase = true) || it.slot?.label?.contains(q, ignoreCase = true) == true }
    }
    val selected = all.firstOrNull { it.key == selectedKey }
    Column(
        modifier.themedSurface(SurfaceKind.Card, OneConfigTheme.shape(12.dp), glass = false).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SearchField(
            query = query,
            onQueryChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = if (slot == null) "Search ${all.size} items" else "Search ${slot.label.lowercase()}",
            size = ControlSize.Regular,
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(label = "All ${all.size}", selected = slot == null, onClick = { onSlot(null) }, size = ControlSize.Compact, sound = null)
            for ((s, entries) in bySlot) {
                Chip(label = "${s.label} ${entries.size}", selected = slot == s, onClick = { onSlot(s) }, size = ControlSize.Compact, sound = null)
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (shown.isEmpty()) {
                Text(
                    when {
                        all.isEmpty() -> "Nothing to wear yet. Items you own and catalog items show up here."
                        query.isBlank() -> "Nothing here yet."
                        else -> "Nothing matches “${query.trim()}”."
                    },
                    Modifier.align(Alignment.Center).padding(16.dp),
                    color = theme.textColorSecondary,
                    style = theme.typography.small,
                )
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(104.dp),
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(shown, key = { it.key }) { entry ->
                        RackTile(entry, entry.key == selectedKey, slot == null, variantPicks, coverFor, { onHover(entry.key, it) }) {
                            onSelect(entry)
                            when (entry) {
                                is RackEntry.Item -> if (entry.worn) onTakeOff(entry.item) else onWear(entry.item)
                                is RackEntry.Mojang -> if (!MojangCapeService.busy) toggleMojangCape(entry.cape, onStatus)
                            }
                        }
                    }
                }
            }
        }
        DetailCard(selected, variantPicks, onWear, onTakeOff, onSelectVariant, onStatus, aura)
    }
}

@Composable
private fun RackTile(
    entry: RackEntry,
    selected: Boolean,
    showSlot: Boolean,
    variantPicks: Map<Int, Int>,
    coverFor: (CosmeticUiItem) -> Int?,
    onHover: (Boolean) -> Unit,
    onClick: () -> Unit,
) {
    val theme = OneConfigTheme.current
    val shape = OneConfigTheme.shape(8.dp)
    val hoverSource = remember { MutableInteractionSource() }
    val hovered by hoverSource.collectIsHoveredAsState()
    LaunchedEffect(hovered) { onHover(hovered) }
    DisposableEffect(Unit) { onDispose { onHover(false) } }
    Column(
        Modifier.fillMaxWidth()
            .themedSurface(SurfaceKind.Field, shape, glass = false)
            .hoverable(hoverSource)
            .then(
                when {
                    entry.worn -> Modifier.border(1.dp, OneConfigTheme.accent, shape)
                    selected -> Modifier.border(1.dp, theme.textColorSecondary, shape)
                    else -> Modifier
                },
            )
            .oneConfigClickable(entry.name, onClick, role = A11yRole.Option, selected = selected, shape = shape, sound = null)
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(OneConfigTheme.shape(6.dp))) {
            when (entry) {
                is RackEntry.Item -> ItemThumbnail(entry.item, variantPicks, coverFor)
                is RackEntry.Mojang -> MojangThumbnail(entry.cape)
            }
            if (entry.worn) {
                Text(
                    "Worn",
                    Modifier.align(Alignment.TopStart).padding(3.dp)
                        .background(OneConfigTheme.accent, OneConfigTheme.shape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                    color = Color(0xFF0B0B0D),
                    style = theme.typography.caption.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.sp),
                )
            }
        }
        Text(entry.name, color = theme.textColor, style = theme.typography.caption.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
        val looks = (entry as? RackEntry.Item)?.item?.variants?.size ?: 1
        val sub = listOfNotNull(entry.slot?.label?.takeIf { showSlot }, entry.tag, "$looks looks".takeIf { looks > 1 }).joinToString(" · ")
        Text(sub, color = theme.textColorSecondary, style = theme.typography.caption.copy(fontSize = 10.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ItemThumbnail(item: CosmeticUiItem, variantPicks: Map<Int, Int>, coverFor: (CosmeticUiItem) -> Int?) {
    val artId = item.artId(selectedVariantId(item, variantPicks))
    val (source, loadTick) = if (artId != null) rememberCosmeticPreviewSource(artId, item.type) else null to 0
    CosmeticThumbnail(source, item.type, "rack-${item.groupId}-$artId-$loadTick", Modifier.fillMaxSize(), checker = false, coverAssetId = coverFor(item))
}

@Composable
private fun MojangThumbnail(cape: MojangCape) {
    val textureVersion = MojangCapeService.textureVersion
    val texture = remember(cape.id, textureVersion) { MojangCapeService.texture(cape) }
    val source = remember(texture) { texture?.let { PlayerPreviewSource.Override(CosmeticEquipment(), mojangCape = it) } }
    CosmeticThumbnail(source, CosmeticType.Cape, "rack-mojang-${cape.id}-$textureVersion", Modifier.fillMaxSize(), checker = false)
}

@Composable
private fun DetailCard(
    entry: RackEntry?,
    variantPicks: Map<Int, Int>,
    onWear: (CosmeticUiItem) -> Unit,
    onTakeOff: (CosmeticUiItem) -> Unit,
    onSelectVariant: (Int, Int) -> Unit,
    onStatus: (String) -> Unit,
    aura: AuraControls,
) {
    val theme = OneConfigTheme.current
    Column(
        Modifier.fillMaxWidth().themedSurface(SurfaceKind.Field, OneConfigTheme.shape(10.dp), glass = false).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (entry == null) {
            Text("Pick an item to see it on you. Picking one in a full slot swaps it.", color = theme.textColorSecondary, style = theme.typography.small)
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(entry.name, color = theme.textColor, style = theme.typography.body.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val subtitle = when (entry) {
                    is RackEntry.Item -> "${entry.tag} · ${entry.item.collection}"
                    is RackEntry.Mojang -> "Minecraft account cape"
                }
                Text(subtitle, color = theme.textColorSecondary, style = theme.typography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(
                text = if (entry.worn) "Take off" else "Wear",
                icon = if (entry.worn) "close" else "tick",
                onClick = {
                    when (entry) {
                        is RackEntry.Item -> if (entry.worn) onTakeOff(entry.item) else onWear(entry.item)
                        is RackEntry.Mojang -> toggleMojangCape(entry.cape, onStatus)
                    }
                },
                style = if (entry.worn) ControlStyle.Footer else ControlStyle.Primary,
                enabled = entry !is RackEntry.Mojang || !MojangCapeService.busy,
                sound = null,
            )
        }
        if (entry is RackEntry.Item) {
            val item = entry.item
            if (item.hasVariants) {
                VariantChips(item.variants, selectedVariantId(item, variantPicks), { onSelectVariant(item.groupId, it) })
            } else {
                Text("One look, no variants.", color = theme.textColorSecondary, style = theme.typography.caption)
            }
            if (item.type == CosmeticType.Aura) {
                PreviewPill(aura.color, aura.onPreview, aura.onSelect)
            }
        }
    }
}

@Composable
private fun WearingStrip(
    items: List<CosmeticUiItem>,
    capes: List<MojangCape>,
    note: String?,
    onTakeOff: (CosmeticUiItem) -> Unit,
    onStatus: (String) -> Unit,
) {
    val theme = OneConfigTheme.current
    val worn = items.filter { it.equipped && it.type != CosmeticType.Emote }
        .sortedBy { RackSlot.of(it.type)?.ordinal ?: Int.MAX_VALUE }
    val activeCape = capes.firstOrNull { it.active }
    val conflicts = remember(worn) { wearConflicts(worn) }
    Column(
        Modifier.fillMaxWidth().themedSurface(SurfaceKind.Card, OneConfigTheme.shape(12.dp), glass = false).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Wearing", color = theme.textColor, style = theme.typography.small.copy(fontWeight = FontWeight.Medium))
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (worn.isEmpty() && activeCape == null) {
                    Text("Nothing worn yet.", color = theme.textColorSecondary, style = theme.typography.small)
                }
                for (item in worn) WornPill(item.name) { onTakeOff(item) }
                if (activeCape != null) WornPill("${activeCape.name} (Minecraft)") { if (!MojangCapeService.busy) toggleMojangCape(activeCape, onStatus) }
            }
        }
        note?.let { Text(it, color = theme.textColorSecondary, style = theme.typography.caption) }
        for (line in conflicts) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(OneConfigTheme.shape(3.dp)).background(WARN))
                Text(line, color = WARN, style = theme.typography.caption)
            }
        }
    }
}

@Composable
private fun WornPill(name: String, onRemove: () -> Unit) {
    val theme = OneConfigTheme.current
    Row(
        Modifier.themedSurface(SurfaceKind.Field, OneConfigTheme.shape(999.dp), glass = false).padding(start = 10.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, color = theme.textColor, style = theme.typography.caption, maxLines = 1)
        IconButton("close", "Take off $name", onRemove, size = ControlSize.Compact, tooltip = null, sound = null)
    }
}

// Names what the worn items do to each other: the catalog's bone-hiding rules, and two items in one rail
// slot that both draw.
internal fun wearConflicts(worn: List<CosmeticUiItem>): List<String> {
    val lines = LinkedHashSet<String>()
    val locals = worn.mapNotNull { item -> item.localCosmetic()?.let { item to it } }
    for ((a, ca) in locals) {
        for ((b, cb) in locals) {
            if (a === b) continue
            val bones = ca.rules.hiddenBonesOf.entries.firstOrNull { it.key.equals(cb.key, ignoreCase = true) }?.value
            if (bones.isNullOrEmpty()) continue
            lines += when {
                bones.any { it.contains("hood", ignoreCase = true) } -> "${a.name} hides the hood of ${b.name}"
                ca.slotKey.equals("full_body", ignoreCase = true) && cb.slotKey.equals("top", ignoreCase = true) ->
                    "${a.name} covers ${b.name}, so the top is hidden"
                else -> "${a.name} hides part of ${b.name}"
            }
        }
    }
    for ((slot, group) in worn.groupBy { RackSlot.of(it.type) }) {
        if (slot == null || group.size < 2) continue
        val names = group.joinToString(" and ") { it.name }
        lines += if (slot == RackSlot.Cape) "$names are both capes and draw over each other; wear one again to keep only it" else "$names are both worn ${slot.place}, so they may overlap"
    }
    return lines.toList()
}

@Composable
internal fun WardrobeEmotes(
    items: List<CosmeticUiItem>,
    status: String?,
    coverForEmote: (Int) -> Int?,
    coverFor: (CosmeticUiItem) -> Int?,
    onStatus: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val theme = OneConfigTheme.current
    val emotes = remember(items) { items.filter { it.owned && it.type == CosmeticType.Emote } }
    val categories = remember(emotes) { emotes.map { it.collection }.distinct() }
    var category by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<Int?>(null) }
    var plays by remember { mutableIntStateOf(0) }
    var wheelSlot by remember { mutableStateOf<Int?>(null) }
    val selected = emotes.firstOrNull { it.groupId == selectedId }
    val shown = remember(emotes, category, query) {
        emotes.filter { (category == null || it.collection == category) && (query.isBlank() || it.name.contains(query.trim(), ignoreCase = true)) }
    }
    val keybindWarning = remember { emoteKeybindWarning() }
    LaunchedEffect(selectedId, plays) {
        PlayerPreviewRenderer.previewEmote(selectedId?.let(CosmeticCatalog::getEmoteDefinition))
    }
    DisposableEffect(Unit) { onDispose { PlayerPreviewRenderer.previewEmote(null) } }
    val rotation = remember { PreviewRotation(FRONT_YAW_DEG) }
    val wheel = EmoteWheels.slots(EmoteWheels.activeIndex)

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        keybindWarning?.let { WardrobeBanner(it, "View keybinds", onAction = { OneConfigUI.open("oneconfig:keybinds") }) }
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            EmoteWheelEditor(
                selectedSlot = wheelSlot,
                coverForEmote = coverForEmote,
                onSelectSlot = { wheelSlot = it },
                modifier = Modifier.width(280.dp).fillMaxHeight(),
            )
            PreviewStage(
                rotation = rotation,
                framing = FULL_FRAMING,
                title = selected?.name,
                status = status,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                hint = "Drag to turn",
            )
            Column(
                Modifier.width(DRAWER_WIDTH).fillMaxHeight()
                    .themedSurface(SurfaceKind.Card, OneConfigTheme.shape(12.dp), glass = false).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Emotes", Modifier.weight(1f), color = theme.textColor, style = theme.typography.body.copy(fontWeight = FontWeight.SemiBold, fontSize = 16.sp))
                    Text("${emotes.size}", color = theme.textColorSecondary, style = theme.typography.caption)
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip(label = "All ${emotes.size}", selected = category == null, onClick = { category = null }, size = ControlSize.Compact, sound = null)
                    for (label in categories) {
                        val count = emotes.count { it.collection == label }
                        Chip(label = "$label $count", selected = category == label, onClick = { category = label }, size = ControlSize.Compact, sound = null)
                    }
                }
                SearchField(query = query, onQueryChange = { query = it }, modifier = Modifier.fillMaxWidth(), placeholder = "Search emotes", size = ControlSize.Regular)
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    if (shown.isEmpty()) {
                        Text(
                            if (emotes.isEmpty()) "No emotes yet." else "No emotes match “${query.trim()}”.",
                            Modifier.align(Alignment.Center).padding(16.dp),
                            color = theme.textColorSecondary,
                            style = theme.typography.small,
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxSize(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(shown, key = { it.groupId }) { emote ->
                                EmoteTile(emote, emote.groupId == selectedId, emote.groupId in wheel, coverFor) {
                                    selectedId = emote.groupId
                                    plays++
                                }
                            }
                        }
                    }
                }
                EmoteDetail(selected, wheelSlot, wheel, onPlay = { plays++ }, onPlace = { emote ->
                    addEmoteToWheel(emote, wheelSlot, onStatus)
                    wheelSlot = null
                }, onClear = { spot ->
                    EmoteWheels.assign(EmoteWheels.activeIndex, spot, null)
                    wheelSlot = null
                })
                Text(
                    "Emotes play on your current outfit. Other players with Dusk+ see them once the emote has loaded on their side.",
                    color = theme.textColorSecondary,
                    style = theme.typography.caption.copy(fontSize = 10.sp),
                )
            }
        }
    }
}

@Composable
private fun EmoteTile(emote: CosmeticUiItem, selected: Boolean, onWheel: Boolean, coverFor: (CosmeticUiItem) -> Int?, onClick: () -> Unit) {
    val theme = OneConfigTheme.current
    val shape = OneConfigTheme.shape(8.dp)
    val cover = coverFor(emote)
    Row(
        Modifier.fillMaxWidth()
            .themedSurface(SurfaceKind.Field, shape, glass = false)
            .then(if (selected) Modifier.border(1.dp, OneConfigTheme.accent, shape) else Modifier)
            .oneConfigClickable(emote.name, onClick, role = A11yRole.Option, selected = selected, shape = shape, sound = null)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (cover != null) {
            CosmeticThumbnail(null, CosmeticType.Emote, "rack-emote-${emote.groupId}", Modifier.size(30.dp).clip(OneConfigTheme.shape(5.dp)), checker = false, coverAssetId = cover)
        }
        Column(Modifier.weight(1f)) {
            Text(emote.name, color = theme.textColor, style = theme.typography.caption.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (onWheel) "On wheel" else emote.collection, color = if (onWheel) OneConfigTheme.accent else theme.textColorSecondary, style = theme.typography.caption.copy(fontSize = 10.sp), maxLines = 1)
        }
    }
}

@Composable
private fun EmoteDetail(
    emote: CosmeticUiItem?,
    wheelSlot: Int?,
    wheel: List<Int?>,
    onPlay: () -> Unit,
    onPlace: (CosmeticUiItem) -> Unit,
    onClear: (Int) -> Unit,
) {
    val theme = OneConfigTheme.current
    Column(
        Modifier.fillMaxWidth().themedSurface(SurfaceKind.Field, OneConfigTheme.shape(10.dp), glass = false).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (emote == null) {
            Text(
                if (wheelSlot != null) "Spot ${wheelSlot + 1} picked. Pick an emote to put on it." else "Pick an emote to play it on the preview, or pick a spot on the wheel first.",
                color = theme.textColorSecondary,
                style = theme.typography.small,
            )
        } else {
            Text(emote.name, color = theme.textColor, style = theme.typography.body.copy(fontWeight = FontWeight.Medium), maxLines = 1)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    text = if (wheelSlot != null) "Put ${emote.name} on spot ${wheelSlot + 1}" else "Add to wheel",
                    icon = "plus",
                    onClick = { onPlace(emote) },
                    modifier = Modifier.weight(1f),
                    style = ControlStyle.Primary,
                    fillWidth = true,
                    sound = null,
                )
                TextButton("Play", "refresh", onPlay, sound = null)
            }
        }
        if (wheelSlot != null && wheel.getOrNull(wheelSlot) != null) {
            TextButton("Clear spot ${wheelSlot + 1}", "trash", { onClear(wheelSlot) }, sound = null)
        }
    }
}
