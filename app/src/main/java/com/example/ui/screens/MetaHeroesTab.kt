package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.MetaHeroStats
import com.example.model.MetaRankFilter
import com.example.ui.theme.CollectorTheme

private val roles = listOf("All roles", "Tank", "Fighter", "Assassin", "Mage", "Marksman", "Support")
private val lanes = listOf("All lanes", "EXP", "Jungle", "Mid", "Gold", "Roam")

@Composable
internal fun MetaHeroesTab(
    state: MetaGuidesUiState,
    onSelectRankFilter: (MetaRankFilter) -> Unit,
    onRetry: () -> Unit,
    onOpenHero: (MetaHeroStats) -> Unit,
    onOpenGuide: (GuideSection) -> Unit,
    onLoadItems: () -> Unit,
    onButtonClickSfx: () -> Unit
) {
    val palette = CollectorTheme.colors
    var query by rememberSaveable { mutableStateOf("") }
    var role by rememberSaveable { mutableStateOf(roles.first()) }
    var lane by rememberSaveable { mutableStateOf(lanes.first()) }

    val ranked = remember(state.heroes) { state.heroes.sortedByDescending { it.tierScore } }
    val shown = remember(ranked, query, role, lane) {
        ranked.filter { hero ->
            (query.isBlank() || hero.heroName.contains(query, ignoreCase = true)) &&
                (role == roles.first() || hero.roles.any { it.equals(role, ignoreCase = true) }) &&
                (lane == lanes.first() || hero.lane.split(" / ").any { it.equals(lane, ignoreCase = true) })
        }
    }
    val itemHits = remember(state.academyEntries, query) {
        if (query.length < 2) emptyList()
        else state.academyEntries.filter { it.name.contains(query, ignoreCase = true) }.take(5)
    }
    LaunchedEffect(query.isNotBlank()) { if (query.isNotBlank()) onLoadItems() }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(76.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (query.isBlank()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                MetaOverviewCard(ranked.take(3), state.rankFilter.label, onOpenHero)
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ShortcutCard("Popular Builds", Icons.Default.Shield, Modifier.weight(1f)) { onOpenGuide(GuideSection.BUILDS) }
                    ShortcutCard("Skills & Tips", Icons.Default.MenuBook, Modifier.weight(1f)) { onOpenGuide(GuideSection.SKILLS) }
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            SearchField(query, { query = it }, "Search heroes, items...", Modifier.testTag("meta_hero_search"))
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DropdownPill(state.rankFilter.label, MetaRankFilter.entries.map { it.label }, Modifier.weight(1f)) { picked ->
                    onButtonClickSfx()
                    MetaRankFilter.entries.firstOrNull { it.label == picked }?.let(onSelectRankFilter)
                }
                DropdownPill(role, roles, Modifier.weight(1f)) { onButtonClickSfx(); role = it }
                DropdownPill(lane, lanes, Modifier.weight(1f)) { onButtonClickSfx(); lane = it }
            }
        }

        items(itemHits, key = { "item_${it.category}_${it.id}" }, span = { GridItemSpan(maxLineSpan) }) { entry ->
            CatalogRow(entry)
        }

        if (state.heroes.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                StatusBlock(
                    isLoading = state.isLoading,
                    message = if (state.isLoading) "Loading the live meta..." else state.errorMessage ?: "No heroes yet.",
                    onRetry = onRetry
                )
            }
        } else if (shown.isEmpty() && itemHits.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { StatusBlock(false, "Nothing matches your search and filters.") }
        }

        items(shown, key = { "${it.heroId}_${it.heroName}" }) { hero -> HeroTile(hero) { onOpenHero(hero) } }

        if (shown.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "Last 7 days of ranked games • tier = win rate + ¼ ban rate",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.muted,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun MetaOverviewCard(top: List<MetaHeroStats>, rankLabel: String, onOpenHero: (MetaHeroStats) -> Unit) {
    val palette = CollectorTheme.colors
    val content = onButtonColor()
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(palette.buttonPrimary, palette.buttonPrimary.copy(alpha = 0.72f))))
    ) {
        Icon(
            Icons.Default.WorkspacePremium,
            contentDescription = null,
            tint = content.copy(alpha = 0.16f),
            modifier = Modifier.size(120.dp).align(Alignment.TopEnd)
        )
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column {
                Text("Meta Overview", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Black), color = content)
                Text("Top picks to win with in $rankLabel", style = MaterialTheme.typography.labelMedium, color = content.copy(alpha = 0.85f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                top.forEachIndexed { index, hero ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(72.dp).clickable { onOpenHero(hero) }.testTag("meta_podium_${index + 1}")
                    ) {
                        GameIcon(hero.iconUrl, hero.heroName, Modifier.size(56.dp), CircleShape)
                        Text(hero.heroName, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("%.1f%% win".format(hero.winRatePct), style = MaterialTheme.typography.labelSmall, color = content.copy(alpha = 0.85f))
                    }
                }
                if (top.isEmpty()) Spacer(Modifier.height(56.dp))
            }
        }
    }
}

@Composable
private fun ShortcutCard(title: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    val palette = CollectorTheme.colors
    Surface(
        color = palette.cardSurface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, palette.border),
        shadowElevation = 2.dp,
        modifier = modifier.clip(RoundedCornerShape(20.dp)).clickable(onClick = onClick)
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = palette.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun DropdownPill(value: String, options: List<String>, modifier: Modifier, onSelect: (String) -> Unit) {
    val palette = CollectorTheme.colors
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Surface(
            color = palette.cardSurface,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).clickable { open = true }
        ) {
            Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 9.dp, bottom = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(value, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = palette.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(20.dp))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(option) }, onClick = { open = false; onSelect(option) })
            }
        }
    }
}

@Composable
private fun HeroTile(hero: MetaHeroStats, onClick: () -> Unit) {
    val palette = CollectorTheme.colors
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).testTag("meta_hero_card_${hero.slug}")
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
            GameIcon(hero.iconUrl, hero.heroName, Modifier.fillMaxSize(), RoundedCornerShape(16.dp))
            Text(
                hero.tierGrade.label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black),
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .clip(RoundedCornerShape(topStart = 16.dp, bottomEnd = 10.dp))
                    .background(tierBadgeColor(hero.tierGrade))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        Text(hero.heroName, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = palette.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("%.1f%%".format(hero.winRatePct), style = MaterialTheme.typography.labelSmall, color = palette.muted)
    }
}
