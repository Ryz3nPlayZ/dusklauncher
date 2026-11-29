@file:OptIn(ExperimentalOneConfigUiApi::class)

package org.polyfrost.polyplus.client.gui.screens.dusk

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.Card
import org.polyfrost.oneconfig.api.ui.v1.components.ChipDefaults
import org.polyfrost.oneconfig.api.ui.v1.components.EmptyState
import org.polyfrost.oneconfig.api.ui.v1.components.ScrollContainer
import org.polyfrost.oneconfig.api.ui.v1.components.TabItem
import org.polyfrost.oneconfig.api.ui.v1.components.TabRow
import org.polyfrost.oneconfig.api.ui.v1.components.TabStyle
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.polyplus.client.dusk.DuskMenu

private const val REFRESH_MS = 1000L
private val GraphWidth = 220.dp
private val GraphHeight = 56.dp
private val BarWidth = 64.dp

/** Remembered across openings, like Dusk's own page. */
private var lastTab = "OVERVIEW"
private var lastLive = false

/** Dusk's Performance page in the Dusk+ window: Dusk measures and words it, this lays it out. */
@Composable
internal fun DuskPerformancePage(header: @Composable () -> Unit) {
    val theme = OneConfigTheme.current
    var tab by remember { mutableStateOf(lastTab) }
    var live by remember { mutableStateOf(lastLive || !DuskMenu.perfHasPlay()) }
    var rows by remember { mutableStateOf(emptyList<Array<*>>()) }

    LaunchedEffect(tab, live) {
        lastTab = tab
        lastLive = live
        while (true) {
            rows = withContext(Dispatchers.Default) { DuskMenu.perf(tab, live) }
            delay(REFRESH_MS)
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        header()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TabRow(
                listOf(TabItem("OVERVIEW", "Overview"), TabItem("CLIENT", "Client"), TabItem("THREADS", "Threads")),
                tab,
                { tab = it },
                style = TabStyle.Chips,
                size = ChipDefaults.size,
                fill = false,
            )
            Box(Modifier.weight(1f))
            if (tab != "THREADS") {
                TabRow(
                    listOf(TabItem(true, "Live"), TabItem(false, "Last 10 s of play")),
                    live,
                    { live = it },
                    style = TabStyle.Chips,
                    size = ChipDefaults.size,
                    fill = false,
                )
            }
        }
        if (!DuskMenu.present) {
            EmptyState("Dusk Client isn't loaded", Modifier.fillMaxSize(), icon = "lightning-01")
            return@Column
        }
        ScrollContainer(rememberScrollState(), Modifier.fillMaxWidth().weight(1f), fadingEdges = true) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                rows.forEach { PerfRow(it) }
            }
        }
    }
}

@Composable
private fun level(name: Any?): Color {
    val theme = OneConfigTheme.current
    return when (name) {
        "ok" -> theme.success
        "info" -> theme.accentTextColor
        "warn" -> theme.warning
        "bad" -> theme.error
        else -> theme.textColor
    }
}

@Composable
private fun PerfRow(row: Array<*>) {
    val theme = OneConfigTheme.current
    val s = { i: Int -> row.getOrNull(i) as? String ?: "" }
    val d = { i: Int -> (row.getOrNull(i) as? Number)?.toDouble() ?: 0.0 }
    when (row.getOrNull(0)) {
        "msg" -> Text(s(1), Modifier.padding(4.dp), color = theme.mutedText, style = theme.typography.body)
        "text" -> Text(s(1), Modifier.padding(horizontal = 4.dp), style = theme.typography.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        "note" -> Text(s(1), Modifier.padding(4.dp), color = theme.mutedText, style = theme.typography.small)
        "head" -> Card(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(s(1), style = theme.typography.body.copy(fontSize = 28.sp, fontWeight = FontWeight.SemiBold))
                    Text("fps", Modifier.padding(bottom = 5.dp), color = theme.mutedText, style = theme.typography.body)
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(s(2), style = theme.typography.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s(3), color = if (s(4).isEmpty()) theme.mutedText else level(s(4)), style = theme.typography.small, maxLines = 2)
                }
            }
        }
        "card" -> Card(Modifier.fillMaxWidth(), label = s(1), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(s(1), color = theme.mutedText, style = theme.typography.small.copy(fontWeight = FontWeight.Medium))
                    (row.getOrNull(2) as? Array<*>).orEmpty().forEachIndexed { i, line ->
                        Text(
                            line as String,
                            color = if (i == 0) theme.textColor else theme.mutedText,
                            style = theme.typography.body,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(Modifier.width(GraphWidth).height(GraphHeight)) {
                    Graph(row.getOrNull(4) as? DoubleArray ?: DoubleArray(0), d(5), level(s(3)))
                    Text(s(6), Modifier.align(Alignment.TopEnd).padding(4.dp), color = theme.mutedText, style = theme.typography.small)
                }
            }
        }
        "part" -> Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val color = level(s(7))
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(s(1), Modifier.weight(1f, fill = false), style = theme.typography.body, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
                Text(s(2), color = theme.mutedText, style = theme.typography.small, maxLines = 1, softWrap = false)
            }
            Cell(s(3), 96, theme.mutedText, TextAlign.Start)
            Cell(s(4) + " ms", 72, color)
            Cell(s(5), 52, theme.mutedText)
            Cell(s(6) + " fps", 64, if (s(6) == "<1") theme.mutedText else color)
            Bar(d(8), if (s(7).isEmpty()) theme.accentTextColor else color)
        }
        "group" -> Card(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) {
            val color = if (s(4) == "dusk") theme.accentTextColor else theme.textColor
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(s(1), Modifier.weight(1f), color = color, style = theme.typography.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Cell(s(2), 52, color)
                Bar(d(3), if (s(4) == "dusk") theme.accentTextColor else theme.mutedText)
            }
        }
        "thread" -> Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val color = if (s(5).isEmpty()) theme.mutedText else level(s(5))
            Text(s(1), Modifier.weight(1f), color = if (s(5) == "info") color else theme.textColor, style = theme.typography.body, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
            Cell(s(2), 120, theme.mutedText, TextAlign.Start)
            Cell(s(3), 52, color)
            Bar(d(4), color)
        }
    }
}

@Composable
private fun Cell(text: String, width: Int, color: Color, align: TextAlign = TextAlign.End) {
    val theme = OneConfigTheme.current
    Text(text, Modifier.width(width.dp), color = color, style = theme.typography.small, textAlign = align, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
}

@Composable
private fun Bar(fraction: Double, color: Color) {
    Box(Modifier.width(BarWidth).height(4.dp).clip(RoundedCornerShape(2.dp)).background(OneConfigTheme.current.mutedText.copy(alpha = 0.18f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0.0, 1.0).toFloat()).background(color))
    }
}

/** The last minute, one bar a second, filling from the right like Dusk's own graph. */
@Composable
private fun Graph(values: DoubleArray, max: Double, color: Color) {
    val track = OneConfigTheme.current.mutedText.copy(alpha = 0.08f)
    Canvas(Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp))) {
        drawRect(track)
        val span = 60
        val slot = size.width / span
        values.forEachIndexed { i, v ->
            val h = (v / max.coerceAtLeast(1e-9)).coerceIn(0.0, 1.0).toFloat() * size.height
            if (h <= 0f) return@forEachIndexed
            val x = (span - values.size + i) * slot
            drawRect(color.copy(alpha = 0.4f), Offset(x, size.height - h), Size((slot - 1f).coerceAtLeast(1f), h))
            drawRect(color, Offset(x, size.height - h), Size((slot - 1f).coerceAtLeast(1f), 1.5f))
        }
    }
}
