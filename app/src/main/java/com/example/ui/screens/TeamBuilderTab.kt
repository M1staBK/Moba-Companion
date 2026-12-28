package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.remote.MobaMetaRepository
import com.example.model.*
import com.example.ui.theme.CollectorTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun TeamBuilderTab(heroes: List<MetaHeroStats>) {
    val context = LocalContext.current.applicationContext
    val repo = remember { MobaMetaRepository(context) }
    val scope = rememberCoroutineScope()
    val palette = CollectorTheme.colors
    var lanes by remember { mutableStateOf(setOf<String>()) }
    var marks by remember(heroes) { mutableStateOf(mapOf<String, Int>()) } // 1 enemy, 2 ban
    var teams by remember(heroes) { mutableStateOf(listOf<TeamPick>()) }
    var status by remember(heroes) { mutableStateOf("Tap 1 to 5 lanes") }
    var busy by remember { mutableStateOf(false) }
    val cache = remember(heroes) { mutableMapOf<String, HeroNode>() }
    val order = listOf("EXP", "Gold", "Mid", "Jungle", "Roam")

    fun find() {
        busy = true
        scope.launch {
            val chosen = order.filter { it in lanes }
            val wanted = heroes.filter { h -> chosen.any { h.lane.contains(it, true) } }
            var failed = 0
            wanted.forEachIndexed { i, h ->
                status = "Loading matchups ${i + 1}/${wanted.size}"
                if (h.heroId !in cache) repo.fetchHeroNode(h)
                    .onSuccess { cache[h.heroId] = it }.onFailure { failed++ }
            }
            // Heroes outside the chosen lanes still need a pick rate, so they can count as threats
            val all = heroes.map {
                cache[it.heroId] ?: HeroNode(it.heroId, it.heroName, emptySet(),
                    it.winRatePct, it.pickRatePct, emptyMap(), emptyMap())
            }
            val enemies = marks.filterValues { it == 1 }.keys
            val bans = marks.filterValues { it == 2 }.keys
            teams = withContext(Dispatchers.Default) {
                TeamBuilderEngine.best(all, chosen, enemies, bans)
            }
            status = when {
                failed > 0 -> "$failed heroes couldn't load and were left out. Tap again to retry."
                teams.isEmpty() -> "No combination found"
                else -> "Best picks, strongest first"
            }
            busy = false
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            ThemeCard {
                Text("Your lanes", color = palette.ink, fontWeight = FontWeight.Black)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    order.forEach { lane ->
                        Pill(lane, lane in lanes, Modifier.weight(1f), !busy) {
                            lanes = if (lane in lanes) lanes - lane else lanes + lane; teams = emptyList()
                        }
                    }
                }
                Text("Tap a hero: once = enemy, twice = ban", color = palette.muted,
                    style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(heroes.sortedBy { it.heroName }, key = { it.heroId }) { h ->
                        val m = marks[h.heroId] ?: 0
                        Column(
                            Modifier.width(60.dp).clickable(enabled = !busy) {
                                marks = marks + (h.heroId to (m + 1) % 3); teams = emptyList()
                            },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            GameIcon(h.iconUrl, h.heroName, Modifier.size(48.dp), CircleShape)
                            Text(if (m == 0) h.heroName else listOf("", "ENEMY", "BAN")[m], maxLines = 1,
                                color = if (m == 0) palette.muted else palette.accentPrimary,
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Pill("Find best picks", true, Modifier.fillMaxWidth(),
                    !busy && lanes.isNotEmpty() && heroes.isNotEmpty()) { find() }
                Text(status, color = palette.muted, style = MaterialTheme.typography.labelMedium)
            }
        }
        items(teams) { team ->
            ThemeCard {
                Text("#${teams.indexOf(team) + 1}", color = palette.accentPrimary, fontWeight = FontWeight.Black)
                Row(Modifier.fillMaxWidth()) {
                    team.heroes.forEach { (lane, h) ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            GameIcon(heroes.firstOrNull { it.heroId == h.id }?.iconUrl.orEmpty(),
                                h.name, Modifier.size(52.dp), CircleShape)
                            Text(h.name, maxLines = 1, color = palette.ink, style = MaterialTheme.typography.labelMedium)
                            Text(lane, color = palette.muted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Text("Win %.1f%%  ·  Synergy %+.1f  ·  Risk %.1f"
                    .format(team.avgWinRate, team.synergy, team.risk), color = palette.muted,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun ThemeCard(content: @Composable ColumnScope.() -> Unit) {
    val palette = CollectorTheme.colors
    Surface(color = palette.cardSurface, shape = RoundedCornerShape(20.dp), shadowElevation = 3.dp,
        border = BorderStroke(1.dp, palette.border), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun Pill(label: String, selected: Boolean, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    val palette = CollectorTheme.colors
    Box(
        modifier.height(44.dp).clip(RoundedCornerShape(50))
            .background(if (selected) palette.buttonPrimary.copy(alpha = if (enabled) 1f else 0.4f) else palette.frostSurface)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(label, maxLines = 1, color = if (selected) onButtonColor() else palette.ink,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
    }
}
