package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backpack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.data.sync.OfflinePack
import com.example.model.AcademyCatalogEntry
import com.example.model.HeroBuildGuide
import com.example.model.LoadState
import com.example.model.MetaHeroStats
import com.example.model.SkillCombo
import com.example.ui.theme.CollectorTheme

@Composable
internal fun GuideTab(
    state: MetaGuidesUiState,
    section: GuideSection,
    onSelectSection: (GuideSection) -> Unit,
    buildQuery: String,
    onBuildQueryChange: (String) -> Unit,
    skillHeroId: String,
    onSelectSkillHero: (String) -> Unit,
    onRetryHeroes: () -> Unit,
    onOpenHero: (MetaHeroStats) -> Unit,
    onLoadAcademyCatalog: (Boolean) -> Unit,
    onLoadHeroBuild: (MetaHeroStats, Boolean) -> Unit,
    onLoadSkillCombos: (String, Boolean) -> Unit,
    onButtonClickSfx: () -> Unit
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionCard(GuideSection.BUILDS, "Hero + items", Icons.Default.Shield, section, Modifier.weight(1f), onSelectSection)
            SectionCard(GuideSection.SKILLS, "Combos & usage", Icons.Default.Bolt, section, Modifier.weight(1f), onSelectSection)
            SectionCard(GuideSection.EQUIPMENT, "Items, talents, spells", Icons.Default.Backpack, section, Modifier.weight(1f), onSelectSection)
        }
        OfflineProgress()
        Box(Modifier.weight(1f)) {
            when (section) {
                GuideSection.EQUIPMENT -> EquipmentList(state, onLoadAcademyCatalog, onButtonClickSfx)
                GuideSection.BUILDS -> BuildList(state, buildQuery, onBuildQueryChange, onRetryHeroes, onOpenHero, onLoadHeroBuild)
                GuideSection.SKILLS -> SkillGuide(state, skillHeroId, onSelectSkillHero, onRetryHeroes, onLoadSkillCombos, onButtonClickSfx)
            }
        }
    }
}

/** Shows how far the offline download has got, only while it is running. */
@Composable
private fun OfflineProgress() {
    val context = LocalContext.current
    val work = remember { WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(OfflinePack.NAME) }
    val infos by work.collectAsState(initial = emptyList())
    val running = infos.firstOrNull { it.state == WorkInfo.State.RUNNING } ?: return
    val total = running.progress.getInt(OfflinePack.TOTAL, 0)
    if (total == 0) return
    Text(
        "Saving for offline: ${running.progress.getInt(OfflinePack.DONE, 0)} of $total heroes",
        style = MaterialTheme.typography.labelSmall,
        color = CollectorTheme.colors.muted
    )
}

@Composable
private fun SectionCard(
    target: GuideSection,
    caption: String,
    icon: ImageVector,
    current: GuideSection,
    modifier: Modifier,
    onSelect: (GuideSection) -> Unit
) {
    val palette = CollectorTheme.colors
    val selected = target == current
    val content = if (selected) onButtonColor() else palette.ink
    Surface(
        color = if (selected) palette.buttonPrimary else palette.cardSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = modifier.clip(RoundedCornerShape(18.dp)).clickable { onSelect(target) }
    ) {
        Column(Modifier.padding(10.dp)) {
            Icon(icon, contentDescription = null, tint = if (selected) content else palette.accentPrimary, modifier = Modifier.size(22.dp))
            Text(target.label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(caption, style = MaterialTheme.typography.labelSmall, color = content.copy(alpha = 0.7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---------------------------------------------------------------- equipment

@Composable
private fun EquipmentList(state: MetaGuidesUiState, onLoad: (Boolean) -> Unit, onButtonClickSfx: () -> Unit) {
    val categories = listOf("Items", "Talents", "Battle Spells")
    var category by rememberSaveable { mutableStateOf(categories.first()) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { onLoad(false) }
    val shown = remember(state.academyEntries, category, query) {
        state.academyEntries.filter { entry ->
            val inCategory = when (category) {
                "Talents" -> entry.category == "Emblem Talent"
                "Battle Spells" -> entry.category == "Battle Spell"
                else -> entry.category != "Emblem Talent" && entry.category != "Battle Spell"
            }
            inCategory && (query.isBlank() || entry.name.contains(query, true) ||
                entry.subtitle.contains(query, true) || entry.description.contains(query, true))
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceChips(categories, category, { it }) { onButtonClickSfx(); category = it }
        SearchField(query, { query = it }, "Search ${category.lowercase()}...")
        if (state.academyEntries.isEmpty()) {
            StatusBlock(
                isLoading = state.isLoadingAcademy,
                message = if (state.isLoadingAcademy) "Loading game data..." else state.academyError ?: "No game data yet.",
                onRetry = { onLoad(true) }
            )
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(shown, key = { "${it.category}_${it.id}" }) { CatalogRow(it) }
                if (shown.isEmpty()) item { StatusBlock(false, "No matching entries.") }
            }
        }
    }
}

/** One item, talent or spell. Tap to read the full description. */
@Composable
internal fun CatalogRow(entry: AcademyCatalogEntry) {
    val palette = CollectorTheme.colors
    var expanded by rememberSaveable(entry.category, entry.id) { mutableStateOf(false) }
    Surface(
        color = palette.cardSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable { expanded = !expanded }
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GameIcon(entry.iconUrl, entry.name, Modifier.size(52.dp))
            Column(Modifier.weight(1f)) {
                Text(entry.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = palette.ink)
                if (entry.subtitle.isNotBlank()) {
                    Text(entry.subtitle, style = MaterialTheme.typography.labelSmall, color = palette.accentPrimary, maxLines = if (expanded) Int.MAX_VALUE else 1, overflow = TextOverflow.Ellipsis)
                }
                if (entry.description.isNotBlank()) {
                    Text(entry.description, style = MaterialTheme.typography.bodySmall, color = palette.muted, maxLines = if (expanded) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- builds

@Composable
private fun BuildList(
    state: MetaGuidesUiState,
    query: String,
    onQueryChange: (String) -> Unit,
    onRetryHeroes: () -> Unit,
    onOpenHero: (MetaHeroStats) -> Unit,
    onLoadBuild: (MetaHeroStats, Boolean) -> Unit
) {
    val heroes = remember(state.heroes, query) {
        state.heroes.sortedByDescending { it.pickRatePct }
            .filter { query.isBlank() || it.heroName.contains(query, true) }
            // An exact name goes first, so "Sun" is not buried under longer names.
            .sortedByDescending { it.heroName.equals(query, true) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SearchField(query, onQueryChange, "Search hero build...")
        if (state.heroes.isEmpty()) {
            StatusBlock(state.isLoading, if (state.isLoading) "Loading heroes..." else state.errorMessage ?: "No heroes yet.", onRetryHeroes)
        } else {
            LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(heroes, key = { it.buildKey }) { hero ->
                    // Only rows that reach the screen ask for their build.
                    LaunchedEffect(hero.buildKey) { onLoadBuild(hero, false) }
                    BuildRow(hero, state.heroBuilds[hero.buildKey], { onOpenHero(hero) }, { onLoadBuild(hero, true) })
                }
                if (heroes.isEmpty()) item { StatusBlock(false, "No hero called \"$query\".") }
            }
        }
    }
}

@Composable
private fun BuildRow(
    hero: MetaHeroStats,
    build: LoadState<List<HeroBuildGuide>>?,
    onOpen: () -> Unit,
    onRetry: () -> Unit
) {
    val palette = CollectorTheme.colors
    val guide = build?.data?.firstOrNull()
    val core = build?.data?.firstOrNull { it.proWinRatePct != null }
    Surface(
        color = palette.cardSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onOpen)
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GameIcon(hero.iconUrl, hero.heroName, Modifier.size(44.dp), CircleShape)
                Column(Modifier.weight(1f)) {
                    Text(hero.heroName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = palette.ink)
                    Text(
                        guide?.laneRole ?: hero.lane,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.muted
                    )
                }
                if (guide != null && guide.battleSpell.isNotBlank()) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(72.dp)) {
                        GameIcon(guide.spellIconUrl, guide.battleSpell, Modifier.size(28.dp), CircleShape)
                        Text(guide.battleSpell, style = MaterialTheme.typography.labelSmall, color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            when {
                guide != null -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Six slots, like the in-game preparation screen.
                        repeat(6) { slot ->
                            val item = guide.items.getOrNull(slot)
                            if (item != null) {
                                GameIcon(item.iconUrl, item.name, Modifier.weight(1f).aspectRatio(1f), CircleShape)
                            } else {
                                Box(Modifier.weight(1f).aspectRatio(1f).clip(CircleShape).background(palette.frostSurface))
                            }
                        }
                    }
                    if (guide.proWinRatePct == null) {
                        Text("Player guide: ${guide.title}", style = MaterialTheme.typography.labelSmall, color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (core != null) {
                        val stats = listOfNotNull(
                            core.proWinRatePct?.let { "Ranked core: %.1f%% win".format(it) },
                            core.emblemSet.takeIf { it.isNotBlank() }
                        ).joinToString(" • ")
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            // With a full build above, show which three items ranked players buy most.
                            if (core !== guide) core.items.forEach { GameIcon(it.iconUrl, it.name, Modifier.size(22.dp), CircleShape) }
                            Text(stats, style = MaterialTheme.typography.labelSmall, color = palette.accentPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                build?.error != null -> Text("Couldn't load. Tap here to retry.", style = MaterialTheme.typography.labelSmall, color = palette.accentPrimary, modifier = Modifier.clickable(onClick = onRetry))
                build?.data != null -> Text("No build published for this hero yet.", style = MaterialTheme.typography.labelSmall, color = palette.muted)
                else -> Text("Loading build...", style = MaterialTheme.typography.labelSmall, color = palette.muted)
            }
        }
    }
}

// ---------------------------------------------------------------- skills

@Composable
private fun SkillGuide(
    state: MetaGuidesUiState,
    selectedId: String,
    onSelectHero: (String) -> Unit,
    onRetryHeroes: () -> Unit,
    onLoadCombos: (String, Boolean) -> Unit,
    onButtonClickSfx: () -> Unit
) {
    val palette = CollectorTheme.colors
    var query by rememberSaveable { mutableStateOf("") }
    val all = remember(state.heroes) { state.heroes.sortedBy { it.heroName } }
    val matches = remember(all, query) { all.filter { query.isBlank() || it.heroName.contains(query, true) } }
    val selected = all.firstOrNull { it.heroId == selectedId } ?: all.firstOrNull()
    LaunchedEffect(selected?.heroId) { selected?.let { onLoadCombos(it.heroId, false) } }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SearchField(query, { query = it }, "Pick a hero...")
        if (selected == null) {
            StatusBlock(state.isLoading, if (state.isLoading) "Loading heroes..." else state.errorMessage ?: "No heroes yet.", onRetryHeroes)
            return@Column
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(matches, key = { it.heroId }) { hero ->
                val active = hero.heroId == selected.heroId
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(60.dp).clickable { onButtonClickSfx(); onSelectHero(hero.heroId) }
                ) {
                    Box(
                        Modifier.clip(CircleShape).background(if (active) palette.buttonPrimary else palette.canvas).padding(3.dp)
                    ) { GameIcon(hero.iconUrl, hero.heroName, Modifier.size(48.dp), CircleShape) }
                    Text(hero.heroName, style = MaterialTheme.typography.labelSmall, color = if (active) palette.accentPrimary else palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        val combos = state.skillCombos[selected.heroId]
        val list = combos?.data
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                list == null && combos?.error != null -> item { StatusBlock(false, combos.error) { onLoadCombos(selected.heroId, true) } }
                list == null -> item { StatusBlock(true, "Loading ${selected.heroName}'s combos...") }
                list.isEmpty() -> item { StatusBlock(false, "No combos published for ${selected.heroName} yet.") }
                else -> items(list) { ComboCard(it) }
            }
        }
    }
}

@Composable
internal fun ComboCard(combo: SkillCombo) {
    val palette = CollectorTheme.colors
    Surface(
        color = palette.cardSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(combo.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = palette.accentPrimary)
            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                combo.skillIcons.forEachIndexed { index, url ->
                    if (index > 0) Icon(Icons.Default.ChevronRight, contentDescription = "then", tint = palette.muted, modifier = Modifier.size(18.dp))
                    GameIcon(url, "${index + 1}", Modifier.size(44.dp), CircleShape)
                }
            }
            if (combo.description.isNotBlank()) {
                Text(combo.description, style = MaterialTheme.typography.bodySmall, color = palette.ink)
            }
        }
    }
}
