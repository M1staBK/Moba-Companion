package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.data.remote.MobaMetaRepository
import com.example.model.*
import com.example.ui.theme.CollectorTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One line of advice. slot says where a tap puts the hero: "b" = ban, or an ally lane slot like "a2". */
private data class Tip(val section: String, val heroId: String, val reason: String, val slot: String?)

private fun coach(
    heroes: List<MetaHeroStats>, nodes: Map<String, HeroNode>, lanes: List<String>,
    allies: Set<String>, enemies: Set<String>, bans: Set<String>
): List<Tip> {
    val byId = heroes.associateBy { it.heroId }
    val free = heroes.filter { it.heroId !in allies && it.heroId !in enemies && it.heroId !in bans }
    fun name(id: String) = byId[id]?.heroName ?: "Hero $id"
    fun laneSlot(h: MetaHeroStats) = lanes.firstOrNull { h.lane.contains(it, true) }?.let { "a${LaneOrder.indexOf(it)}" }
    val tips = ArrayList<Tip>()

    // Threats already on the board
    enemies.forEach { e ->
        allies.forEach { a ->
            val d = nodes[a]?.counters?.get(e) ?: 0.0
            if (d > 0) tips.add(Tip("Watch out", e, "counters your ${name(a)} (+%.1f)".format(d), null))
        }
    }

    // Bans: strong and contested heroes, plus anything that counters your picks
    fun danger(h: MetaHeroStats) = allies.sumOf { (nodes[it]?.counters?.get(h.heroId) ?: 0.0).coerceAtLeast(0.0) }
    free.sortedByDescending { (it.winRatePct - 50) + it.banRatePct * 0.15 + it.pickRatePct * 0.3 + danger(it) }
        .take(5).forEach {
            val extra = if (danger(it) > 0) " · counters your team" else ""
            tips.add(Tip("Suggested bans", it.heroId,
                "win %.1f%% · banned %.0f%%".format(it.winRatePct, it.banRatePct) + extra, "b"))
        }

    // Counter picks for each enemy
    enemies.forEach { e ->
        nodes[e]?.counters.orEmpty().entries
            .filter { c -> c.value > 0 && free.any { it.heroId == c.key } }
            .sortedByDescending { it.value }.take(3)
            .forEach { c ->
                tips.add(Tip("Counters to ${name(e)}", c.key, "+%.1f win rate against them".format(c.value),
                    byId[c.key]?.let { laneSlot(it) }))
            }
    }

    // Best single heroes for each empty lane
    lanes.forEach { lane ->
        fun edge(h: MetaHeroStats) = enemies.sumOf { nodes[it]?.counters?.get(h.heroId) ?: 0.0 }
        fun risk(h: MetaHeroStats) = enemies.sumOf { nodes[h.heroId]?.counters?.get(it) ?: 0.0 }
        free.filter { it.lane.contains(lane, true) }
            .sortedByDescending { (it.winRatePct - 50) + edge(it) - risk(it) }
            .take(3).forEach {
                tips.add(Tip("$lane picks", it.heroId,
                    "win %.1f%% · vs enemy %+.1f".format(it.winRatePct, edge(it) - risk(it)),
                    "a${LaneOrder.indexOf(lane)}"))
            }
    }
    return tips
}

private val BlueSide = Color(0xFF2F6BD8)
private val RedSide = Color(0xFFD83A52)
private val LaneOrder = listOf("EXP", "Gold", "Mid", "Roam", "Jungle")

/** Draft board. Slot keys: b = blue bans, r = red bans, a = ally (one per lane), e = enemy. */
@Composable
internal fun TeamBuilderTab(heroes: List<MetaHeroStats>) {
    val context = LocalContext.current.applicationContext
    val repo = remember { MobaMetaRepository(context) }
    val scope = rememberCoroutineScope()
    val palette = CollectorTheme.colors
    var slots by remember(heroes) { mutableStateOf(mapOf<String, String>()) }
    var target by remember { mutableStateOf("a0") }
    var picking by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var teams by remember(heroes) { mutableStateOf(listOf<TeamPick>()) }
    var status by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var tips by remember(heroes) { mutableStateOf(listOf<Tip>()) }
    var show by remember { mutableStateOf(false) }
    val cache = remember(heroes) { mutableMapOf<String, HeroNode>() }

    fun ids(group: Char) = slots.filterKeys { it[0] == group }.values.toSet()

    fun fill(heroId: String) {
        if (heroId in slots.values) return
        slots = slots + (target to heroId)
        // Move on to the next empty slot on the same side
        (0..4).map { "${target[0]}$it" }.firstOrNull { it !in slots }?.let { target = it }
        picking = false
        query = ""
    }

    fun suggest() {
        val lanes = LaneOrder.filterIndexed { i, _ -> "a$i" !in slots }
        val allies = ids('a')
        val enemies = ids('e')
        val bans = ids('b') + ids('r')
        busy = true
        scope.launch {
            val wanted = heroes.filter { h -> h.heroId in allies || h.heroId in enemies || lanes.any { h.lane.contains(it, true) } }
            var failed = 0
            wanted.forEachIndexed { i, h ->
                status = "Loading ${i + 1}/${wanted.size}"
                if (h.heroId !in cache) repo.fetchHeroNode(h)
                    .onSuccess { cache[h.heroId] = it }.onFailure { failed++ }
            }
            val all = heroes.map {
                cache[it.heroId] ?: HeroNode(it.heroId, it.heroName, emptySet(),
                    it.winRatePct, it.pickRatePct, emptyMap(), emptyMap())
            }
            status = "Comparing teams"
            teams = withContext(Dispatchers.Default) {
                TeamBuilderEngine.best(all, lanes, enemies, bans, locked = allies.toList(),
                    poolPerLane = if (lanes.size >= 4) 10 else 15)
            }
            tips = coach(heroes, cache, lanes, allies, enemies, bans)
            status = when {
                failed > 0 -> "$failed heroes couldn't load and were left out"
                else -> "Your draft advice. Tap a hero to use it."
            }
            busy = false
            show = true
        }
    }

    @Composable
    fun Portrait(key: String, side: Color, size: Int) {
        val hero = heroes.firstOrNull { it.heroId == slots[key] }
        Box(
            Modifier.size(size.dp).clip(CircleShape).background(palette.cardSurface)
                .border(if (target == key) 3.dp else 1.5.dp, if (target == key) palette.accentPrimary else side, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (hero != null) GameIcon(hero.iconUrl, hero.heroName, Modifier.fillMaxSize(), CircleShape)
            else Text("+", color = side, fontWeight = FontWeight.Black)
        }
    }

    fun tap(key: String) {
        target = key
        if (key in slots) { slots = slots - key; teams = emptyList() }
        else { query = ""; picking = true }
    }

    @Composable
    fun Bans(group: String, title: String, side: Color) {
        Surface(color = side.copy(alpha = 0.18f), shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, side.copy(alpha = 0.5f)), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(8.dp)) {
                Text(title, color = palette.ink, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    repeat(5) { i ->
                        Box(Modifier.clip(CircleShape).clickable(enabled = !busy) { tap("$group$i") }) {
                            Portrait("$group$i", side, 46)
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun Team(group: String, side: Color, labels: List<String>, modifier: Modifier) {
        Column(modifier.clip(RoundedCornerShape(16.dp)).background(side.copy(alpha = 0.18f))) {
            labels.forEachIndexed { i, label ->
                val hero = heroes.firstOrNull { it.heroId == slots["$group$i"] }
                Row(
                    Modifier.weight(1f).fillMaxWidth().clickable(enabled = !busy) { tap("$group$i") }.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Portrait("$group$i", side, 54)
                    Spacer(Modifier.width(8.dp))
                    Column {
                        Text(hero?.heroName ?: label, color = palette.ink, maxLines = 2, fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge)
                        if (hero != null) Text(label, color = palette.muted, style = MaterialTheme.typography.labelSmall)
                    }
                }
                if (i < 4) HorizontalDivider(color = side.copy(alpha = 0.35f))
            }
        }
    }

    val matches = heroes.filter { it.heroName.contains(query.trim(), true) && it.heroId !in slots.values }
        .sortedBy { it.heroName }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true,
            placeholder = { Text("Search hero") }, shape = RoundedCornerShape(50))
        if (query.isNotBlank() && !picking) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(matches, key = { it.heroId }) { h ->
                Column(Modifier.width(60.dp).clickable { fill(h.heroId); teams = emptyList() },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    GameIcon(h.iconUrl, h.heroName, Modifier.size(46.dp), CircleShape)
                    Text(h.heroName, maxLines = 1, color = palette.ink, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Bans("b", "BLUE BANS", BlueSide)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Team("a", BlueSide, listOf("Exp", "Gold", "Mid", "Roam", "Jungle"), Modifier.weight(1f))
            Team("e", RedSide, List(5) { "Enemy ${it + 1}" }, Modifier.weight(1f))
        }
        Bans("r", "RED BANS", RedSide)
        Button(
            onClick = { suggest() },
            enabled = !busy && heroes.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = palette.buttonPrimary, contentColor = onButtonColor())
        ) { Text(if (busy) status else "Suggest everything", fontWeight = FontWeight.Bold) }
        Spacer(Modifier.height(2.dp))
    }

    if (picking) Dialog(onDismissRequest = { picking = false; query = "" }) {
        Surface(color = palette.cardSurface, shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(12.dp).heightIn(max = 520.dp)) {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("Search hero") }, shape = RoundedCornerShape(50))
                LazyVerticalGrid(GridCells.Adaptive(64.dp)) {
                    gridItems(matches, key = { it.heroId }) { h ->
                        Column(Modifier.clickable { fill(h.heroId); teams = emptyList() }.padding(4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            GameIcon(h.iconUrl, h.heroName, Modifier.size(50.dp), CircleShape)
                            Text(h.heroName, maxLines = 1, color = palette.ink, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }

    if (show) Dialog(onDismissRequest = { show = false }) {
        Surface(color = palette.cardSurface, shape = RoundedCornerShape(20.dp)) {
            LazyColumn(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item { Text(status, color = palette.ink, fontWeight = FontWeight.Bold) }
                itemsIndexed(tips) { i, tip ->
                    val h = heroes.firstOrNull { it.heroId == tip.heroId }
                    if (i == 0 || tips[i - 1].section != tip.section)
                        Text(tip.section, color = palette.accentPrimary, fontWeight = FontWeight.Black)
                    Row(Modifier.fillMaxWidth().clickable(enabled = tip.slot != null) {
                        val key = if (tip.slot == "b") (0..4).map { "b$it" }.firstOrNull { it !in slots } else tip.slot
                        if (key != null && tip.heroId !in slots.values) slots = slots + (key to tip.heroId)
                        show = false
                    }, verticalAlignment = Alignment.CenterVertically) {
                        GameIcon(h?.iconUrl.orEmpty(), h?.heroName.orEmpty(), Modifier.size(40.dp), CircleShape)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(h?.heroName ?: "Hero", color = palette.ink, fontWeight = FontWeight.Bold)
                            Text(tip.reason, color = palette.muted, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                if (teams.isNotEmpty()) item {
                    Text("Best team combos", color = palette.accentPrimary, fontWeight = FontWeight.Black)
                }
                items(teams) { team ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(palette.frostSurface)
                        .clickable {
                            team.heroes.forEach { (lane, h) ->
                                val i = LaneOrder.indexOf(lane)
                                if (i >= 0) slots = slots + ("a$i" to h.id)
                            }
                            show = false
                        }.padding(10.dp)) {
                        team.heroes.forEach { (lane, h) -> Text("$lane · ${h.name}", color = palette.ink) }
                        Text("Win %.1f%%  ·  Synergy %+.1f  ·  Risk %.1f".format(team.avgWinRate, team.synergy, team.risk),
                            color = palette.muted, style = MaterialTheme.typography.labelSmall)
                    }
                }
                item { TextButton(onClick = { show = false }) { Text("Close", color = palette.accentPrimary) } }
            }
        }
    }
}
