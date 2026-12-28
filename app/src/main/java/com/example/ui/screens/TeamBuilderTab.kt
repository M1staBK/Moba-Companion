package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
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
    var marks by remember(heroes) { mutableStateOf(mapOf<String, Int>()) } // 1 enemy, 2 ban, 3 ally
    var teams by remember(heroes) { mutableStateOf(listOf<TeamPick>()) }
    var status by remember(heroes) { mutableStateOf("Tap 1 to 5 lanes") }
    var mode by remember { mutableStateOf(2) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("All") }
    var show by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val cache = remember(heroes) { mutableMapOf<String, HeroNode>() }
    val order = listOf("EXP", "Gold", "Mid", "Jungle", "Roam")

    fun find() {
        busy = true
        scope.launch {
            val chosen = order.filter { it in lanes }
            val wanted = heroes.filter { h -> marks[h.heroId] == 3 || chosen.any { h.lane.contains(it, true) } }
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
                TeamBuilderEngine.best(all, chosen, enemies, bans, locked = marks.filterValues { it == 3 }.keys.toList())
            }
            status = when {
                failed > 0 -> "$failed heroes couldn't load and were left out. Tap again to retry."
                teams.isEmpty() -> "No combination found"
                else -> "Best picks, strongest first"
            }
            busy = false
            show = true
        }
    }

    fun ids(m: Int) = marks.filterValues { it == m }.keys.toList()

    @Composable
    fun Slot(id: String?, m: Int, size: Int) {
        val h = heroes.firstOrNull { it.heroId == id }
        Box(Modifier.size(size.dp).clip(CircleShape).background(palette.frostSurface)
            .clickable(enabled = !busy) { if (id != null) { marks = marks - id; teams = emptyList() } else mode = m },
            contentAlignment = Alignment.Center) {
            if (h != null) GameIcon(h.iconUrl, h.heroName, Modifier.fillMaxSize(), CircleShape)
            else Text("+", color = if (mode == m) palette.accentPrimary else palette.muted)
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Ban strip, like the in-game draft: up to 10 bans
        Text("BANS", color = palette.muted, style = MaterialTheme.typography.labelSmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            repeat(10) { Slot(ids(2).getOrNull(it), 2, 32) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(3 to "Ally pick", 2 to "Ban", 1 to "Enemy pick").forEach { (m, t) ->
                Pill(t, mode == m, Modifier.weight(1f), !busy) { mode = m }
            }
        }
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text("Search hero") }, shape = RoundedCornerShape(50))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("All") + order) { l -> Pill(l, filter == l, Modifier.width(64.dp), true) { filter = l } }
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("ALLY", color = palette.accentPrimary, style = MaterialTheme.typography.labelSmall)
                repeat(5) { Slot(ids(3).getOrNull(it), 3, 44) }
            }
            LazyVerticalGrid(GridCells.Adaptive(54.dp), Modifier.weight(1f)) {
                gridItems(heroes.filter {
                    it.heroName.contains(query.trim(), true) && (filter == "All" || it.lane.contains(filter, true))
                }.sortedBy { it.heroName }, key = { it.heroId }) { h ->
                    val taken = h.heroId in marks
                    Column(Modifier.clickable(enabled = !busy && !taken) {
                        if (ids(mode).size < if (mode == 2) 10 else 5) {
                            marks = marks + (h.heroId to mode); teams = emptyList(); query = ""
                        }
                    }.padding(3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        GameIcon(h.iconUrl, h.heroName, Modifier.size(48.dp).alpha(if (taken) 0.3f else 1f), CircleShape)
                        Text(h.heroName, maxLines = 1, color = palette.ink, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.End) {
                Text("ENEMY", color = palette.muted, style = MaterialTheme.typography.labelSmall)
                repeat(5) { Slot(ids(1).getOrNull(it), 1, 44) }
            }
        }
        Text("Suggest heroes for these lanes", color = palette.muted, style = MaterialTheme.typography.labelSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            order.forEach { lane ->
                Pill(lane, lane in lanes, Modifier.weight(1f), !busy) {
                    lanes = if (lane in lanes) lanes - lane else lanes + lane; teams = emptyList()
                }
            }
        }
        val fits = lanes.size + ids(3).size <= 5
        Pill(if (!fits) "Too many lanes for your ally picks" else if (busy) status else "Find best picks", true,
            Modifier.fillMaxWidth(), !busy && fits && lanes.isNotEmpty()) { find() }
        Spacer(Modifier.height(4.dp))
    }

    if (show) Dialog(onDismissRequest = { show = false }) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { ThemeCard { Text(status, color = palette.ink); Pill("Close", true, Modifier.fillMaxWidth(), true) { show = false } } }
            items(teams) { team ->
                ThemeCard {
                    team.heroes.forEach { (lane, h) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GameIcon(heroes.firstOrNull { it.heroId == h.id }?.iconUrl.orEmpty(), h.name,
                                Modifier.size(40.dp), CircleShape)
                            Text("  $lane · ${h.name}", color = palette.ink, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text("Win %.1f%%  ·  Synergy %+.1f  ·  Risk %.1f".format(team.avgWinRate, team.synergy, team.risk),
                        color = palette.muted)
                }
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
