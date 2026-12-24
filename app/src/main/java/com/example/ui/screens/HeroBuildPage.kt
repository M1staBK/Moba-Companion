package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.HeroMetaDetail
import com.example.model.LoadState
import com.example.model.MetaHeroStats
import com.example.model.SkillCombo
import com.example.ui.theme.CollectorTheme

/** Everything about playing a hero: builds, skill combos, counter build and matchup notes. */
@Composable
internal fun HeroBuildPage(
    hero: MetaHeroStats,
    detail: HeroMetaDetail?,
    isLoadingDetail: Boolean,
    detailError: String?,
    combos: LoadState<List<SkillCombo>>?,
    onRetryDetail: () -> Unit,
    onRetryCombos: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = CollectorTheme.colors
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = palette.cardSurface,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.2.dp, palette.border),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.88f).dp)
                .testTag("hero_build_page")
        ) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // The header stays put so the page can always be closed.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GameIcon(hero.iconUrl, hero.heroName, Modifier.size(48.dp), CircleShape)
                    Column(Modifier.weight(1f)) {
                        Text(hero.heroName, style = MaterialTheme.typography.titleLarge, color = palette.ink)
                        Text(hero.lane, style = MaterialTheme.typography.bodySmall, color = palette.muted)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = palette.muted)
                    }
                }

                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()).padding(bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SectionTitle("RECOMMENDED BUILDS")
                    when {
                        detail != null && detail.buildGuides.isNotEmpty() -> detail.buildGuides.forEach { BuildGuideCard(it) }
                        detail != null -> StatusBlock(false, "No item build published for ${hero.heroName} yet.")
                        isLoadingDetail -> StatusBlock(true, "Loading builds...")
                        else -> StatusBlock(false, detailError ?: "Could not load builds.", onRetryDetail)
                    }

                    SectionTitle("SKILL COMBOS")
                    val list = combos?.data
                    when {
                        list == null && combos?.error != null -> StatusBlock(false, combos.error, onRetryCombos)
                        list == null -> StatusBlock(true, "Loading combos...")
                        list.isEmpty() -> StatusBlock(false, "No combos published for ${hero.heroName} yet.")
                        else -> list.forEach { ComboCard(it) }
                    }

                    detail?.counterBuild?.let { CounterBuildSection(it) }
                    detail?.officialNotes?.takeIf { it.isNotEmpty() }?.let { OfficialNotesSection(it) }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = CollectorTheme.colors.ink
    )
}
