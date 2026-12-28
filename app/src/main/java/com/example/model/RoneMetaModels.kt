package com.example.model

enum class MetaRankFilter(val label: String, val apiParam: String) {
    ALL("All Ranks", "all"),
    EPIC("Epic", "epic"),
    LEGEND("Legend", "legend"),
    MYTHIC("Mythic", "mythic"),
    HONOR("Honor", "honor"),
    GLORY("Glory", "glory")
}

enum class MetaTierGrade(val label: String) {
    S_PLUS("S+"),
    S("S"),
    A("A"),
    B("B"),
    C("C");

    companion object {
        fun fromScore(winRatePct: Double, pickRatePct: Double, banRatePct: Double): MetaTierGrade {
            val weighted = (winRatePct - 48.0) * 1.6 + pickRatePct * 0.65 + banRatePct * 0.45
            return when {
                weighted >= 18.0 -> S_PLUS
                weighted >= 10.0 -> S
                weighted >= 3.0 -> A
                weighted >= -2.5 -> B
                else -> C
            }
        }
    }
}

data class MetaHeroStats(
    val heroId: String,
    val slug: String,
    val heroName: String,
    val roles: List<String>,
    val lane: String,
    val rankTier: String,
    val pickRatePct: Double,
    val banRatePct: Double,
    val winRatePct: Double,
    val tierGrade: MetaTierGrade,
    val tierScore: Double,
    val iconUrl: String
)

data class HeroCounterMatchup(
    val heroId: String,
    val heroName: String,
    val winRatePct: Double,
    val deltaWinRatePct: Double,
    val note: String,
    val iconUrl: String
)

data class HeroBuildItem(
    val name: String,
    val category: String,
    val iconUrl: String = ""
)

data class HeroBuildGuide(
    val title: String,
    val laneRole: String,
    /** Null for player-written guides, which have no measured win rate. */
    val proWinRatePct: Double?,
    val emblemSet: String,
    val battleSpell: String,
    val skillPriority: String,
    val items: List<HeroBuildItem>,
    val comboTip: String,
    val spellIconUrl: String = ""
)

/** A named skill sequence for one hero: which skills to press, in order, and when. */
data class SkillCombo(
    val title: String,
    val description: String,
    val skillIcons: List<String>
)

/** Loading state for data that is fetched one hero at a time. */
data class LoadState<T>(
    val isLoading: Boolean = false,
    val data: T? = null,
    val error: String? = null
)

data class CounterBuildItem(
    val name: String,
    val reason: String,
    val iconUrl: String = ""
)

/** Rule-based "how to build against this hero" advice (not live match data). */
data class CounterBuildPlan(
    val headline: String,
    val traits: List<String>,
    val items: List<CounterBuildItem>,
    val note: String
)

data class HeroMetaDetail(
    val heroStats: MetaHeroStats,
    val strongAgainst: List<HeroCounterMatchup>,
    val counteredBy: List<HeroCounterMatchup>,
    val synergies: List<HeroCounterMatchup>,
    val buildGuides: List<HeroBuildGuide>,
    val skillSummary: List<Pair<String, String>>,
    val counterBuild: CounterBuildPlan? = null,
    /** Moonton's own matchup notes (strong / weak / assist descriptions). */
    val officialNotes: List<Pair<String, String>> = emptyList()
)


/** Catalog data supplied by the independent Rone Arena public API. */
data class AcademyCatalogEntry(
    val id: String,
    val name: String,
    val category: String,
    val iconUrl: String = "",
    val subtitle: String = "",
    val description: String = ""
)


/** Live professional-league information from the independent Rone Arena API. */
data class EsportsMatch(
    val league: String,
    val dateLabel: String,
    val startAt: String,
    val localTime: String,
    val team1: String,
    val team2: String,
    val score1: Int? = null,
    val score2: Int? = null,
    val bestOf: Int = 3,
    val status: String = "scheduled",
    val round: String = "",
    val matchId: String = ""
)

data class EsportsStanding(
    val rank: Int,
    val teamName: String,
    val fullName: String,
    val matchPoints: Int,
    val wins: Int,
    val losses: Int,
    val netGameWins: Int,
    val gamesWon: Int,
    val gamesLost: Int
)

data class EsportsOverview(
    val league: String,
    val matches: List<EsportsMatch>,
    val standings: List<EsportsStanding>,
    val fetchedAt: Long = System.currentTimeMillis()
)
