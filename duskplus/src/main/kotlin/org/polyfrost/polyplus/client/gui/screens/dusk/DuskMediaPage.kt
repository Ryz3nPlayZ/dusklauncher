@file:OptIn(ExperimentalOneConfigUiApi::class)

package org.polyfrost.polyplus.client.gui.screens.dusk

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.polyfrost.compose.backend.asComposeImageBitmap
import org.polyfrost.compose.render.PolyBitmap
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.Card
import org.polyfrost.oneconfig.api.ui.v1.components.ChipDefaults
import org.polyfrost.oneconfig.api.ui.v1.components.ControlSize
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.EmptyState
import org.polyfrost.oneconfig.api.ui.v1.components.EscapeCloses
import org.polyfrost.oneconfig.api.ui.v1.components.LoadState
import org.polyfrost.oneconfig.api.ui.v1.components.ScrollContainer
import org.polyfrost.oneconfig.api.ui.v1.components.TabItem
import org.polyfrost.oneconfig.api.ui.v1.components.TabRow
import org.polyfrost.oneconfig.api.ui.v1.components.TabStyle
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.polyplus.client.dusk.DuskMenu
import org.polyfrost.polyplus.client.gui.SOCIAL_ASSETS
import org.polyfrost.polyplus.client.gui.ThemedIcon
import org.polyfrost.polyplus.client.gui.screens.settings.rememberRefresh
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.util.Collections
import javax.imageio.ImageIO
import kotlin.math.roundToInt

// Dusk's MediaScreen tabs, in its order
private const val SCREENSHOTS = 0
private const val VIDEOS = 1
private const val SETTINGS = 4
private const val CLIPS = 2
private const val REPLAYS = 3
private const val THUMB_MAX = 320
private const val FULL_MAX = 2048
private val MinTile = 180.dp
private val Gap = 8.dp

// shortcut: keyed by path, so a file replaced under the same name shows its old thumbnail until restart
private val thumbs: MutableMap<String, ImageBitmap> = Collections.synchronizedMap(object : LinkedHashMap<String, ImageBitmap>(16, 0.75f, true) {
    override fun removeEldestEntry(eldest: Map.Entry<String, ImageBitmap>) = size > 64
})

/** Decodes [bytes], scaled down to fit [max] on its longer side; [firstFrame] keeps only the top square of an animated block texture. */
internal fun decode(bytes: ByteArray, max: Int, firstFrame: Boolean = false): ImageBitmap? = runCatching {
    var img = ImageIO.read(ByteArrayInputStream(bytes)) ?: return null
    if (firstFrame && img.height > img.width && img.height % img.width == 0) img = img.getSubimage(0, 0, img.width, img.width)
    if (img.width > max || img.height > max) {
        val k = minOf(max / img.width.toFloat(), max / img.height.toFloat())
        val w = (img.width * k).roundToInt().coerceAtLeast(1)
        val h = (img.height * k).roundToInt().coerceAtLeast(1)
        val small = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        small.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            drawImage(img, 0, 0, w, h, null)
            dispose()
        }
        img = small
    }
    PolyBitmap.fromAwt(img).asComposeImageBitmap()
}.getOrNull()

@Composable
private fun rememberMediaImage(tab: Int, path: String, max: Int): ImageBitmap? {
    val key = "$tab:$path"
    return produceState(if (max == THUMB_MAX) thumbs[key] else null, key, max) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) { DuskMenu.mediaImage(tab, path)?.let { decode(it, max) } }
        if (max == THUMB_MAX) value?.let { thumbs[key] = it }
    }.value
}

/** Dusk's caps labels in Dusk+'s sentence case; acronyms stay as they are. */
private fun sentence(s: String): String = s.split(' ').joinToString(" ") { w ->
    if (w in setOf("HUD", "HEVC", "H.264")) w else w.lowercase()
}.replaceFirstChar { it.uppercase() }

/** Dusk's Media page in the Dusk+ window: screenshots, videos, clips and replays, and the recording settings. */
@Composable
internal fun DuskMediaPage(header: @Composable () -> Unit) {
    val theme = OneConfigTheme.current
    var tab by remember { mutableIntStateOf(SCREENSHOTS) }
    var reload by remember { mutableIntStateOf(0) }
    var files by remember { mutableStateOf<List<DuskMenu.MediaFile>?>(null) }
    var viewing by remember { mutableStateOf<Int?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    val tick = rememberRefresh()

    LaunchedEffect(tab, reload) {
        if (tab == SETTINGS) return@LaunchedEffect
        val t = tab
        files = withContext(Dispatchers.IO) { DuskMenu.media(t) }
    }
    val pickTab = { t: Int ->
        if (t != tab) {
            tab = t
            files = null
            viewing = null
            note = null
        }
    }
    val delete = { f: DuskMenu.MediaFile ->
        note = DuskMenu.deleteMedia(tab, f.path)
        thumbs.remove("$tab:${f.path}")
        val left = files.orEmpty().filter { it.path != f.path }
        files = left
        viewing = viewing?.let { if (left.isEmpty()) null else it.coerceAtMost(left.lastIndex) }
    }
    val open = { f: DuskMenu.MediaFile, i: Int ->
        when (tab) {
            CLIPS, REPLAYS -> DuskMenu.watchMedia(f.path)?.let { note = it }
            VIDEOS -> DuskMenu.openMedia(f.path)
            else -> viewing = i
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        header()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TabRow(
                listOf("Screenshots", "Videos", "Clips", "Replays", "Settings").mapIndexed { i, l -> TabItem(i.toString(), l) },
                tab.toString(),
                { pickTab(it.toInt()) },
                style = TabStyle.Chips,
                size = ChipDefaults.size,
                fill = false,
            )
            val status = remember(tab, tick, note) { note ?: DuskMenu.mediaStatus(tab) }
            Text(status.orEmpty(), Modifier.weight(1f), color = theme.mutedText, style = theme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (tab != SETTINGS) {
                TextButton("Open folder", { DuskMenu.openMediaFolder(tab) }, style = ControlStyle.Secondary)
            }
        }
        val list = files
        val shown = viewing?.let { list?.getOrNull(it) }
        when {
            !DuskMenu.present -> EmptyState("Dusk Client isn't loaded", Modifier.fillMaxSize())
            tab == SETTINGS -> Settings(tick)
            list == null -> EmptyState("Loading", Modifier.fillMaxSize(), state = LoadState.Loading)
            list.isEmpty() -> {
                val (head, body) = remember(tab) { DuskMenu.mediaEmpty(tab) }
                EmptyState(sentence(head), Modifier.fillMaxSize(), text = body)
            }
            shown != null -> Viewer(
                tab, shown, viewing!!, list.size,
                onStep = { viewing = (viewing!! + it).coerceIn(0, list.lastIndex) },
                onDelete = { delete(shown) },
                onClose = { viewing = null },
            )
            else -> ScrollContainer(rememberScrollState(), Modifier.fillMaxWidth().weight(1f), fadingEdges = true) {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val cols = ((maxWidth + Gap) / (MinTile + Gap)).toInt().coerceAtLeast(1)
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Gap)) {
                        list.withIndex().chunked(cols).forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Gap)) {
                                row.forEach { (i, f) -> Tile(tab, f, Modifier.weight(1f), onOpen = { open(f, i) }, onDelete = { delete(f) }) }
                                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Thumb(tab: Int, f: DuskMenu.MediaFile, max: Int, modifier: Modifier) {
    val theme = OneConfigTheme.current
    val img = rememberMediaImage(tab, f.path, max)
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(theme.mutedText.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
        if (img != null) {
            Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit, filterQuality = FilterQuality.Medium)
        } else {
            ThemedIcon(SOCIAL_ASSETS + if (tab == SCREENSHOTS) "image-01.svg" else "video-recorder.svg", theme.mutedText, 24.dp)
        }
        if (tab != SCREENSHOTS && max == THUMB_MAX) {
            Box(Modifier.align(Alignment.BottomStart).padding(6.dp)) { ThemedIcon(SOCIAL_ASSETS + "play-circle.svg", theme.textColor, 18.dp) }
        }
    }
}

@Composable
private fun Tile(tab: Int, f: DuskMenu.MediaFile, modifier: Modifier, onOpen: () -> Unit, onDelete: () -> Unit) {
    val theme = OneConfigTheme.current
    var sure by remember(f.path) { mutableStateOf(false) }
    val recording = tab == CLIPS || tab == REPLAYS
    Card(modifier, contentPadding = PaddingValues(8.dp)) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Thumb(tab, f, THUMB_MAX, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clickable(onClick = onOpen))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(f.title, style = theme.typography.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(f.info, color = theme.mutedText, style = theme.typography.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(
                    if (recording) "Watch" else if (tab == VIDEOS) "Open" else "View",
                    onOpen,
                    Modifier.weight(1f),
                    style = ControlStyle.Secondary,
                    size = ControlSize.Compact,
                    enabled = !recording || DuskMenu.canWatchMedia(),
                )
                TextButton(if (sure) "Sure?" else "Delete", { if (sure) onDelete() else sure = true }, style = ControlStyle.Danger, size = ControlSize.Compact)
            }
        }
    }
}

/** A screenshot full size, with the newer and older ones a click away. */
@Composable
private fun Viewer(tab: Int, f: DuskMenu.MediaFile, index: Int, count: Int, onStep: (Int) -> Unit, onDelete: () -> Unit, onClose: () -> Unit) {
    val theme = OneConfigTheme.current
    var sure by remember(f.path) { mutableStateOf(false) }
    EscapeCloses { onClose() }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Thumb(tab, f, FULL_MAX, Modifier.fillMaxWidth().weight(1f))
        Text(
            "${f.title}  ·  ${f.info}  ·  ${index + 1}/$count",
            color = theme.mutedText,
            style = theme.typography.small,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton("Newer", { onStep(-1) }, style = ControlStyle.Secondary, size = ControlSize.Compact, enabled = index > 0)
            TextButton("Open", { DuskMenu.openMedia(f.path) }, style = ControlStyle.Secondary, size = ControlSize.Compact)
            TextButton(if (sure) "Sure?" else "Delete", { if (sure) onDelete() else sure = true }, style = ControlStyle.Danger, size = ControlSize.Compact)
            TextButton("Older", { onStep(1) }, style = ControlStyle.Secondary, size = ControlSize.Compact, enabled = index < count - 1)
            TextButton("Close", onClose, style = ControlStyle.Primary, size = ControlSize.Compact)
        }
    }
}

@Composable
private fun Settings(tick: Int) {
    val theme = OneConfigTheme.current
    var changes by remember { mutableIntStateOf(0) }
    val rows = remember(tick, changes) { DuskMenu.mediaSettings() }
    ScrollContainer(rememberScrollState(), Modifier.fillMaxSize(), fadingEdges = true) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEachIndexed { i, s ->
                if (s.kind == "section") {
                    Text(sentence(s.label), Modifier.padding(start = 4.dp, top = 6.dp), color = theme.mutedText, style = theme.typography.small)
                    return@forEachIndexed
                }
                Card(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(sentence(s.label), color = if (s.enabled || s.kind == "note") theme.textColor else theme.mutedText, style = theme.typography.body)
                            Text(s.help, color = theme.mutedText, style = theme.typography.small, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            s.choices.forEach { (value, label) ->
                                TextButton(
                                    sentence(label),
                                    { DuskMenu.setMediaSetting(i, value); changes++ },
                                    Modifier.width(if (label.length > 6) 96.dp else 60.dp),
                                    style = if (value == s.current) ControlStyle.Primary else ControlStyle.Secondary,
                                    size = ControlSize.Compact,
                                    enabled = s.enabled,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
