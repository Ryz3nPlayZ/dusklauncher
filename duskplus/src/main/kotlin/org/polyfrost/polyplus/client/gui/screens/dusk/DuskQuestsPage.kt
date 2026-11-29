@file:OptIn(ExperimentalOneConfigUiApi::class)

package org.polyfrost.polyplus.client.gui.screens.dusk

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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.Card
import org.polyfrost.oneconfig.api.ui.v1.components.ChipDefaults
import org.polyfrost.oneconfig.api.ui.v1.components.ControlSize
import org.polyfrost.oneconfig.api.ui.v1.components.ControlStyle
import org.polyfrost.oneconfig.api.ui.v1.components.EmptyState
import org.polyfrost.oneconfig.api.ui.v1.components.LoadState
import org.polyfrost.oneconfig.api.ui.v1.components.ScrollContainer
import org.polyfrost.oneconfig.api.ui.v1.components.TabItem
import org.polyfrost.oneconfig.api.ui.v1.components.TabRow
import org.polyfrost.oneconfig.api.ui.v1.components.TabStyle
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.TextButton
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.polyplus.client.dusk.DuskMenu

private val ClaimWidth = 76.dp

/** Dusk's Quests page in the Dusk+ window: the streak, today's and this week's boards, and achievements. */
@Composable
internal fun DuskQuestsPage(header: @Composable () -> Unit) {
    val theme = OneConfigTheme.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf("QUESTS") }
    var reload by remember { mutableIntStateOf(0) }
    var boards by remember { mutableStateOf<Result<DuskMenu.Quests>?>(null) }
    var status by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(reload) {
        val r = withContext(Dispatchers.IO) { DuskMenu.quests() }
        // a failed re-read keeps the boards already shown
        if (r.isSuccess || boards?.isSuccess != true) boards = r
    }
    val claim = { id: String ->
        if (!busy) {
            busy = true
            status = "Claiming..." to false
            scope.launch {
                val r = withContext(Dispatchers.IO) { DuskMenu.claimQuest(id) }
                busy = false
                r.onSuccess { (paid, q) ->
                    boards = Result.success(q)
                    status = (if (paid > 0) "+$paid coins" else "Nothing to claim yet.") to false
                }.onFailure { status = (it.message ?: it.toString()) to true }
            }
        }
    }
    val q = boards?.getOrNull()

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        header()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TabRow(
                listOf(TabItem("QUESTS", "Quests"), TabItem("ACHIEVEMENTS", "Achievements")),
                tab,
                { tab = it },
                style = TabStyle.Chips,
                size = ChipDefaults.size,
                fill = false,
            )
            if (q != null) Text("${q.coins} coins", color = theme.accentTextColor, style = theme.typography.body)
            Text(
                status?.first.orEmpty(),
                Modifier.weight(1f),
                color = if (status?.second == true) theme.error else theme.mutedText,
                style = theme.typography.small,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (q != null && q.claimable > 0) {
                TextButton("Claim all (${q.claimable})", { claim("all") }, style = ControlStyle.Primary, enabled = !busy)
            }
        }
        val failed = boards?.exceptionOrNull()
        when {
            !DuskMenu.present -> EmptyState("Dusk Client isn't loaded", Modifier.fillMaxSize(), icon = "star-filled")
            failed != null -> EmptyState("Couldn't load quests", Modifier.fillMaxSize(), text = failed.message ?: failed.toString()) {
                TextButton("Try again", { reload++ }, style = ControlStyle.Primary)
            }
            q == null -> EmptyState("Loading quests", Modifier.fillMaxSize(), state = LoadState.Loading)
            else -> ScrollContainer(rememberScrollState(), Modifier.fillMaxWidth().weight(1f), fadingEdges = true) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (tab == "QUESTS") {
                        StreakCard(q.streak, busy) { claim("streak") }
                        Label("Daily  ·  new in ${until(q.dailyReset, q.readAt)}")
                        q.daily.forEach { QuestRow(it, busy) { claim(it.id) } }
                        Label("Weekly  ·  new in ${until(q.weeklyReset, q.readAt)}")
                        q.weekly.forEach { QuestRow(it, busy) { claim(it.id) } }
                    } else {
                        Label("Achievements stay on your profile as badges.")
                        q.achievements.forEach { QuestRow(it, busy) { claim(it.id) } }
                    }
                }
            }
        }
    }
}

/** Time left of a reset [seconds] after the boards were read at [readAt]. */
private fun until(seconds: Long, readAt: Long): String {
    val left = (seconds - (System.currentTimeMillis() - readAt) / 1000).coerceAtLeast(0)
    val d = left / 86400
    val h = left % 86400 / 3600
    val m = left % 3600 / 60
    return when {
        d > 0 -> "${d}d ${h}h"
        h > 0 -> "${h}h ${m}m"
        else -> "${m.coerceAtLeast(1)}m"
    }
}

@Composable
private fun Label(text: String) {
    val theme = OneConfigTheme.current
    Text(text, Modifier.padding(start = 4.dp, top = 6.dp), color = theme.mutedText, style = theme.typography.small)
}

@Composable
private fun StreakCard(s: DuskMenu.Streak, busy: Boolean, onClaim: () -> Unit) {
    val theme = OneConfigTheme.current
    Card(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Daily streak  ·  ${s.days} ${if (s.days == 1L) "day" else "days"}", style = theme.typography.body)
                Text(
                    if (s.done) "Today counts. Come back tomorrow to keep it going."
                    else "Play ${s.needMinutes} minutes today: ${minOf(s.todayMinutes, s.needMinutes)} / ${s.needMinutes}",
                    color = theme.mutedText,
                    style = theme.typography.small,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                // the week's payouts, today's lit
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    s.cycle.forEachIndexed { i, coins ->
                        val today = i == s.cycleDay
                        val past = i < s.cycleDay
                        val fill = when {
                            today && s.done -> theme.success.copy(alpha = 0.3f)
                            today -> theme.textColor.copy(alpha = 0.2f)
                            past -> theme.success.copy(alpha = 0.12f)
                            else -> theme.mutedText.copy(alpha = 0.08f)
                        }
                        Text(
                            coins.toString(),
                            Modifier.width(34.dp).clip(RoundedCornerShape(6.dp)).background(fill).padding(vertical = 2.dp),
                            color = if (today) theme.accentTextColor else if (past) theme.success else theme.mutedText,
                            style = theme.typography.small,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            Claim(s.done, s.claimed, "+${s.coins}", busy, onClaim)
        }
    }
}

@Composable
private fun QuestRow(q: DuskMenu.Quest, busy: Boolean, onClaim: () -> Unit) {
    val theme = OneConfigTheme.current
    Card(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(q.title, color = if (q.claimed) theme.mutedText else theme.textColor, style = theme.typography.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(theme.mutedText.copy(alpha = 0.18f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(q.fraction.toFloat().coerceIn(0f, 1f)).background(if (q.done) theme.success else theme.accentTextColor))
                    }
                    Text(q.count, color = theme.mutedText, style = theme.typography.small, maxLines = 1)
                }
            }
            Text("+${q.coins}", color = if (q.claimed) theme.mutedText else theme.accentTextColor, style = theme.typography.body)
            Claim(q.done, q.claimed, null, busy, onClaim)
        }
    }
}

@Composable
private fun Claim(done: Boolean, claimed: Boolean, pending: String?, busy: Boolean, onClaim: () -> Unit) {
    val theme = OneConfigTheme.current
    when {
        claimed -> TextButton("Claimed", {}, Modifier.width(ClaimWidth), style = ControlStyle.Secondary, size = ControlSize.Compact, enabled = false)
        done -> TextButton("Claim", onClaim, Modifier.width(ClaimWidth), style = ControlStyle.Primary, size = ControlSize.Compact, enabled = !busy)
        else -> Text(pending ?: "...", Modifier.width(ClaimWidth), color = theme.mutedText, style = theme.typography.small, textAlign = TextAlign.Center)
    }
}
