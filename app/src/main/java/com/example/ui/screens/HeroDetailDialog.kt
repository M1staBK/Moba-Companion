package com.example.ui.screens

import com.example.model.MetaHeroStats
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.model.CounterBuildPlan
import com.example.model.HeroBuildGuide
import com.example.model.HeroCounterMatchup
import com.example.model.HeroMetaDetail
import com.example.model.MetaTierGrade
import com.example.ui.components.rememberMlbbSquareImageRequest
import com.example.ui.theme.CollectorTheme
import com.example.ui.theme.RarityUncommon
import com.example.ui.theme.StudioCrimson
import com.example.ui.theme.StudioGold
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.heightIn

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HeroDetailGuideDialog(
    detail: HeroMetaDetail?,
    isLoading: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onOpenGuide: (MetaHeroStats) -> Unit
) {
    val palette = CollectorTheme.colors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = palette.cardSurface,
            shape = RoundedCornerShape(24.dp),
            shadowElevation = 10.dp,
            border = BorderStroke(1.2.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.88f).dp)
                .testTag("hero_meta_detail_dialog")
        ) {
            if (isLoading && detail == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(color = palette.accentPrimary)
                    Text(
                        text = "Loading counters & build guides...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.muted
                    )
                }
            } else if (detail != null) {
                val hero = detail.heroStats
                val tierColor = tierBadgeColor(hero.tierGrade)
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.frostSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            if (hero.iconUrl.isNotBlank()) {
                                AsyncImage(
                                    model = rememberMlbbSquareImageRequest(hero.iconUrl),
                                    contentDescription = hero.heroName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(hero.heroName.take(2), color = palette.accentPrimary)
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = hero.heroName,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = palette.ink
                                )
                                Surface(
                                    color = tierColor.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(7.dp)
                                ) {
                                    Text(
                                        text = hero.tierGrade.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                                        color = tierColor,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "${hero.roles.joinToString(" / ")} • ${hero.lane}",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.muted
                            )
                        }
                        Button(
                            onClick = { onOpenGuide(hero) },
                            contentPadding = PaddingValues(horizontal = 14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = palette.buttonPrimary, contentColor = onButtonColor()),
                            modifier = Modifier.testTag("hero_open_guide")
                        ) { Text("Guide") }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = palette.muted)
                        }
                    }

                    // Live Win / Pick / Ban progress breakdown
                    Surface(
                        color = palette.frostSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, palette.border),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatRateBar("Win Rate", hero.winRatePct, RarityUncommon)
                            StatRateBar("Pick Rate", hero.pickRatePct, palette.accentPrimary)
                            StatRateBar("Ban Rate", hero.banRatePct, StudioCrimson)
                        }
                    }

                    // Counters & Matchups
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Shield,
                                contentDescription = null,
                                tint = StudioCrimson,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "HERO COUNTERS & MATCHUPS",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.ink
                            )
                        }

                        if (detail.counteredBy.isEmpty() && detail.strongAgainst.isEmpty() && detail.synergies.isEmpty()) {
                            Text(
                                text = errorMessage
                                    ?: "No matchup records returned yet for ${hero.heroName} from arena.rone.dev.",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.muted
                            )
                        } else {
                            if (detail.counteredBy.isNotEmpty()) {
                                MatchupGroupCard(
                                    title = "Countered By (Hard Matchups)",
                                    accent = StudioCrimson,
                                    items = detail.counteredBy
                                )
                            }
                            if (detail.strongAgainst.isNotEmpty()) {
                                MatchupGroupCard(
                                    title = "Strong Against",
                                    accent = RarityUncommon,
                                    items = detail.strongAgainst
                                )
                            }
                            if (detail.synergies.isNotEmpty()) {
                                MatchupGroupCard(
                                    title = "Best Teammate Synergies",
                                    accent = palette.accentPrimary,
                                    items = detail.synergies
                                )
                            }
                        }
                    }

                    // Counter build (rule based) and Moonton's own matchup notes
                    detail.counterBuild?.let { plan -> CounterBuildSection(plan = plan) }
                    if (detail.officialNotes.isNotEmpty()) {
                        OfficialNotesSection(notes = detail.officialNotes)
                    }

                    // Build Guides
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.Build,
                                contentDescription = null,
                                tint = palette.accentPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "RECOMMENDED BUILD GUIDES",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.ink
                            )
                        }

                        if (detail.buildGuides.isEmpty()) {
                            Text(
                                text = "No item build guide returned by arena.rone.dev for ${hero.heroName}.",
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.muted
                            )
                        } else {
                            detail.buildGuides.forEach { guide ->
                                BuildGuideCard(guide = guide)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatRateBar(
    label: String,
    percent: Double,
    color: Color
) {
    val palette = CollectorTheme.colors
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = palette.muted)
            Text(
                text = "%.2f%%".format(percent),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = color
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        LinearProgressIndicator(
            progress = { (percent / 100.0).toFloat().coerceIn(0f, 1f) },
            color = color,
            trackColor = palette.cardSurface,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MatchupGroupCard(
    title: String,
    accent: Color,
    items: List<HeroCounterMatchup>
) {
    val palette = CollectorTheme.colors
    Surface(
        color = palette.frostSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = accent
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items.forEach { m ->
                    Surface(
                        color = palette.cardSurface,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, palette.border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (m.iconUrl.isNotBlank()) {
                                AsyncImage(
                                    model = rememberMlbbSquareImageRequest(m.iconUrl),
                                    contentDescription = m.heroName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = m.heroName,
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.ink
                            )
                            if (m.winRatePct > 0.0) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "%.1f%%".format(m.winRatePct) +
                                        if (m.deltaWinRatePct != 0.0) " (%+.1f)".format(m.deltaWinRatePct) else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuildGuideCard(guide: HeroBuildGuide) {
    val palette = CollectorTheme.colors
    Surface(
        color = palette.frostSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${guide.title} • ${guide.laneRole}",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = palette.ink
                )
                Text(
                    text = guide.proWinRatePct?.let { "%.1f%% WR".format(it) }.orEmpty(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = RarityUncommon
                )
            }
            Text(
                text = listOfNotNull(
                    guide.emblemSet.takeIf { it.isNotBlank() }?.let { "Emblem: $it" },
                    guide.battleSpell.takeIf { it.isNotBlank() }?.let { "Spell: $it" }
                ).joinToString("  •  "),
                style = MaterialTheme.typography.labelSmall,
                color = palette.accentPrimary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                guide.items.forEach { item ->
                    Surface(
                        color = palette.cardSurface,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, palette.border)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (item.iconUrl.isNotBlank()) {
                                AsyncImage(
                                    model = rememberMlbbSquareImageRequest(item.iconUrl),
                                    contentDescription = item.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                            }
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.ink
                            )
                        }
                    }
                }
            }
            if (guide.comboTip.isNotBlank()) {
                Text(
                    text = guide.comboTip,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp),
                    color = palette.ink.copy(alpha = 0.88f)
                )
            }
        }
    }
}

internal fun tierBadgeColor(grade: MetaTierGrade): Color = when (grade) {
    MetaTierGrade.S_PLUS -> Color(0xFFE11D48)
    MetaTierGrade.S -> Color(0xFFD97706)
    MetaTierGrade.A -> Color(0xFF0284C7)
    MetaTierGrade.B -> Color(0xFF10B981)
    MetaTierGrade.C -> Color(0xFF64748B)
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CounterBuildSection(plan: CounterBuildPlan) {
    val palette = CollectorTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.Shield,
                contentDescription = null,
                tint = StudioGold,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "COUNTER BUILD",
                style = MaterialTheme.typography.titleMedium,
                color = palette.ink
            )
        }
        Surface(
            color = palette.frostSurface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, StudioGold.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = plan.headline,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = palette.ink
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    plan.traits.forEach { trait ->
                        Surface(
                            color = palette.cardSurface,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, palette.border)
                        ) {
                            Text(
                                text = trait,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.accentPrimary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                plan.items.forEach { item ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(palette.cardSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            if (item.iconUrl.isNotBlank()) {
                                AsyncImage(
                                    model = rememberMlbbSquareImageRequest(item.iconUrl),
                                    contentDescription = item.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = item.name.take(1),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = StudioGold
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = palette.ink
                            )
                            Text(
                                text = item.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.muted
                            )
                        }
                    }
                }
                Text(
                    text = plan.note,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.muted
                )
            }
        }
    }
}

@Composable
private fun OfficialNotesSection(notes: List<Pair<String, String>>) {
    val palette = CollectorTheme.colors
    Surface(
        color = palette.frostSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "FROM THE GAME'S OWN HERO NOTES",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = palette.accentPrimary
            )
            notes.forEach { (label, text) ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = palette.ink
                )
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted
                )
            }
        }
    }
}
