package com.example.model

/** One hero's data. counters/partners map another heroId to a win-rate change in points. */
data class HeroNode(
    val id: String, val name: String, val lanes: Set<String>,
    val winRate: Double, val pickRate: Double,
    val counters: Map<String, Double>, val partners: Map<String, Double>
)

data class TeamPick(
    val heroes: List<Pair<String, HeroNode>>, // lane to hero
    val score: Double, val avgWinRate: Double, val synergy: Double, val risk: Double
)

object TeamBuilderEngine {
    fun best(
        all: List<HeroNode>, lanes: List<String>,
        enemies: Set<String> = emptySet(), bans: Set<String> = emptySet(),
        results: Int = 5, locked: List<String> = emptyList(), poolPerLane: Int = 15
    ): List<TeamPick> {
        if (lanes.isEmpty()) return emptyList()
        val byId = all.associateBy { it.id }
        val free = all.filter { it.id !in bans && it.id !in enemies && it.id !in locked }

        // Pull rarely picked heroes toward 50% so small samples don't top the list
        fun strength(h: HeroNode) = (h.winRate - 50.0) * h.pickRate / (h.pickRate + 0.5)

        // A popular counter is more dangerous; a known enemy counter counts in full
        fun threat(enemy: String, delta: Double): Double {
            val chance = if (enemy in enemies) 1.0
                else if (enemy in bans) 0.0
                else ((byId[enemy]?.pickRate ?: 0.0) / 10.0).coerceIn(0.05, 0.6)
            return delta.coerceAtLeast(0.0) * chance
        }
        fun risk(h: HeroNode) = h.counters.entries.sumOf { threat(it.key, it.value) }

        val pools = lanes.map { lane ->
            free.filter { h -> h.lanes.any { it.equals(lane, ignoreCase = true) } }
                .sortedByDescending { strength(it) - 0.5 * risk(it) }
                .take(poolPerLane)
        }
        val top = ArrayList<TeamPick>()
        val fixed = locked.mapNotNull { byId[it] }
        val team = ArrayList(fixed)

        fun evaluate() {
            var synergy = 0.0
            for (i in team.indices) for (j in i + 1 until team.size) {
                val a = team[i]; val b = team[j]
                val seen = listOfNotNull(a.partners[b.id], b.partners[a.id])
                if (seen.isNotEmpty()) synergy += seen.average()
            }
            // Extra penalty when one enemy counters two or more of the team
            val shared = team.flatMap { it.counters.entries }.groupBy({ it.key }, { it.value })
                .filter { it.value.size > 1 }
                .entries.sumOf { threat(it.key, it.value.sum()) }
            val n = team.size
            val teamRisk = (team.sumOf { risk(it) } + shared) / n
            val pairs = (n * (n - 1) / 2).coerceAtLeast(1)
            val score = team.sumOf { strength(it) } / n + 0.8 * synergy / pairs - 0.6 * teamRisk
            if (top.size == results && score <= top.last().score) return
            top.add(TeamPick(fixed.map { "Picked" to it } + lanes.zip(team.drop(fixed.size)), score,
                team.sumOf { it.winRate } / n, synergy / pairs, teamRisk))
            top.sortByDescending { it.score }
            if (top.size > results) top.removeAt(top.lastIndex)
        }

        fun search(i: Int) {
            if (i == pools.size) { evaluate(); return }
            for (h in pools[i]) {
                if (team.any { it.id == h.id }) continue
                team.add(h); search(i + 1); team.removeAt(team.lastIndex)
            }
        }
        search(0)
        return top
    }
}
