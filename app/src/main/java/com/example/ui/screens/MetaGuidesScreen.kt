package com.example.ui.screens

import androidx.compose.material.icons.filled.Groups
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AcademyCatalogEntry
import com.example.model.EsportsOverview
import com.example.model.HeroBuildGuide
import com.example.model.HeroMetaDetail
import com.example.model.LoadState
import com.example.model.MetaHeroStats
import com.example.model.MetaRankFilter
import com.example.model.SkillCombo
import com.example.ui.components.SettingsGearButton
import com.example.ui.theme.CollectorTheme

data class MetaGuidesUiState(
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val rankFilter: MetaRankFilter = MetaRankFilter.MYTHIC,
    val heroes: List<MetaHeroStats> = emptyList(),
    val academyEntries: List<AcademyCatalogEntry> = emptyList(),
    val isLoadingAcademy: Boolean = false,
    val academyError: String? = null,
    val esportsOverview: EsportsOverview? = null,
    val isLoadingEsports: Boolean = false,
    val esportsError: String? = null,
    val heroBuilds: Map<String, LoadState<List<HeroBuildGuide>>> = emptyMap(),
    val skillCombos: Map<String, LoadState<List<SkillCombo>>> = emptyMap(),
    val isLoadingDetail: Boolean = false,
    val selectedHeroDetail: HeroMetaDetail? = null,
    val detailError: String? = null
)

/** Builds differ by rank, so the rank is part of the key. */
val MetaHeroStats.buildKey: String get() = "$rankTier:$heroId"

internal enum class MetaTab(val label: String, val icon: ImageVector) {
    ESPORT("Esport", Icons.Default.EmojiEvents),
    META("Meta", Icons.Default.BarChart),
    GUIDE("Guide", Icons.Default.MenuBook),
    TEAM("Team", Icons.Default.Groups)
}

internal enum class GuideSection(val label: String) {
    BUILDS("Builds"),
    SKILLS("Skills"),
    EQUIPMENT("Equipments")
}

@Composable
fun MetaGuidesScreen(
    metaState: MetaGuidesUiState,
    onSelectRankFilter: (MetaRankFilter) -> Unit,
    onRefreshMeta: () -> Unit,
    onOpenHeroDetail: (MetaHeroStats) -> Unit,
    onDismissHeroDetail: () -> Unit,
    onLoadAcademyCatalog: (Boolean) -> Unit,
    onLoadEsports: (String, Boolean) -> Unit,
    onLoadHeroBuild: (MetaHeroStats, Boolean) -> Unit,
    onLoadSkillCombos: (String, Boolean) -> Unit,
    onOpenSettings: () -> Unit = {},
    onButtonClickSfx: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = CollectorTheme.colors
    var tab by rememberSaveable { mutableStateOf(MetaTab.META) }
    var guideSection by rememberSaveable { mutableStateOf(GuideSection.BUILDS) }
    var buildQuery by rememberSaveable { mutableStateOf("") }
    var skillHeroId by rememberSaveable { mutableStateOf("") }
    // Set while a build is open, so the loaded hero shows as a build page instead of the meta stats.
    var buildHeroId by rememberSaveable { mutableStateOf("") }
    val openHero: (MetaHeroStats) -> Unit = { onButtonClickSfx(); buildHeroId = ""; onOpenHeroDetail(it) }
    val openBuild: (MetaHeroStats) -> Unit = { hero ->
        onButtonClickSfx()
        buildHeroId = hero.heroId
        onOpenHeroDetail(hero)
        onLoadSkillCombos(hero.heroId, false)
    }

    // The header and tabs stay put; only the content of the chosen tab scrolls.
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.canvas)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.TrendingUp, contentDescription = null, tint = palette.accentPrimary, modifier = Modifier.size(36.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "MOBA META",
                    style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black),
                    color = palette.ink
                )
                Text("Your MOBA Companion", style = MaterialTheme.typography.labelMedium, color = palette.muted)
            }
            if (tab != MetaTab.ESPORT) {
                IconButton(
                    onClick = {
                        onButtonClickSfx()
                        if (tab == MetaTab.GUIDE && guideSection == GuideSection.EQUIPMENT) onLoadAcademyCatalog(true)
                        else onRefreshMeta()
                    },
                    modifier = Modifier.testTag("refresh_meta_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = palette.accentPrimary)
                }
            }
            SettingsGearButton(onClick = onOpenSettings)
        }

        Surface(
            color = palette.cardSurface,
            shape = RoundedCornerShape(50),
            shadowElevation = 3.dp,
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                MetaTab.entries.forEach { entry ->
                    val selected = tab == entry
                    val content = if (selected) onButtonColor() else palette.ink
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) palette.buttonPrimary else palette.cardSurface)
                            .clickable {
                                onButtonClickSfx()
                                // Entering the Guide always starts on the full list of builds.
                                if (entry == MetaTab.GUIDE && tab != MetaTab.GUIDE) {
                                    guideSection = GuideSection.BUILDS
                                    buildQuery = ""
                                }
                                tab = entry
                            }
                            .testTag("meta_tab_${entry.name.lowercase()}"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(entry.icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(entry.label, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = content)
                    }
                }
            }
        }

        Box(Modifier.weight(1f)) {
            when (tab) {
                MetaTab.TEAM -> TeamBuilderTab(metaState.heroes)
                MetaTab.ESPORT -> EsportTab(
                    overview = metaState.esportsOverview,
                    isLoading = metaState.isLoadingEsports,
                    error = metaState.esportsError,
                    onLoad = onLoadEsports,
                    onButtonClickSfx = onButtonClickSfx
                )
                MetaTab.META -> MetaHeroesTab(
                    state = metaState,
                    onSelectRankFilter = onSelectRankFilter,
                    onRetry = onRefreshMeta,
                    onOpenHero = openHero,
                    onOpenGuide = { section -> onButtonClickSfx(); buildQuery = ""; guideSection = section; tab = MetaTab.GUIDE },
                    onLoadItems = { onLoadAcademyCatalog(false) },
                    onButtonClickSfx = onButtonClickSfx
                )
                MetaTab.GUIDE -> GuideTab(
                    state = metaState,
                    section = guideSection,
                    onSelectSection = { onButtonClickSfx(); guideSection = it },
                    buildQuery = buildQuery,
                    onBuildQueryChange = { buildQuery = it },
                    skillHeroId = skillHeroId,
                    onSelectSkillHero = { skillHeroId = it },
                    onRetryHeroes = onRefreshMeta,
                    onOpenHero = openBuild,
                    onLoadAcademyCatalog = onLoadAcademyCatalog,
                    onLoadHeroBuild = onLoadHeroBuild,
                    onLoadSkillCombos = onLoadSkillCombos,
                    onButtonClickSfx = onButtonClickSfx
                )
            }
        }
    }

    val buildHero = metaState.heroes.firstOrNull { it.heroId == buildHeroId }
    if (buildHero != null) {
        HeroBuildPage(
            hero = buildHero,
            detail = metaState.selectedHeroDetail?.takeIf { it.heroStats.heroId == buildHero.heroId },
            isLoadingDetail = metaState.isLoadingDetail,
            detailError = metaState.detailError,
            combos = metaState.skillCombos[buildHero.heroId],
            onRetryDetail = { onOpenHeroDetail(buildHero) },
            onRetryCombos = { onLoadSkillCombos(buildHero.heroId, true) },
            onDismiss = {
                onButtonClickSfx()
                buildHeroId = ""
                onDismissHeroDetail()
            }
        )
    } else if (metaState.selectedHeroDetail != null || metaState.isLoadingDetail || metaState.detailError != null) {
        HeroDetailGuideDialog(
            detail = metaState.selectedHeroDetail,
            isLoading = metaState.isLoadingDetail,
            errorMessage = metaState.detailError,
            onDismiss = {
                onButtonClickSfx()
                onDismissHeroDetail()
            },
            onOpenGuide = { hero ->
                onButtonClickSfx()
                buildQuery = hero.heroName
                skillHeroId = hero.heroId
                guideSection = GuideSection.BUILDS
                tab = MetaTab.GUIDE
                onDismissHeroDetail()
            }
        )
    }
}
