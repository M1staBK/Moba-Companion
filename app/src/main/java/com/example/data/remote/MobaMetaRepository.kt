package com.example.data.remote

import android.content.Context
import com.example.model.AcademyCatalogEntry
import com.example.model.CounterBuildAdvisor
import com.example.model.CounterBuildItem
import com.example.model.CounterBuildPlan
import com.example.model.EsportsMatch
import com.example.model.EsportsOverview
import com.example.model.EsportsStanding
import com.example.model.HeroBuildGuide
import com.example.model.HeroBuildItem
import com.example.model.HeroCounterMatchup
import com.example.model.HeroMetaDetail
import com.example.model.MetaHeroStats
import com.example.model.MetaRankFilter
import com.example.model.MetaTierGrade
import com.example.model.SkinCatalogItem
import com.example.model.SkillCombo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import org.json.JSONArray
import org.json.JSONObject
import retrofit2.Retrofit
import retrofit2.http.GET
import retrofit2.http.Url
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

interface MobaMetaApi {
    @GET
    suspend fun get(@Url url: String): ResponseBody
}

/**
 * Meta data for the MOBA Companion Meta tab.
 *
 * Source: the Rone Arena community API (the same ranked-match statistics MLBBDex publishes), last 7 days.
 * Important facts about that API, taken from its documentation:
 *  - win / pick / ban rates come back as FRACTIONS (0.44 = 44%), so they are multiplied by 100 here;
 *  - roles and lanes are NOT part of the rank list, they come from /heroes/positions;
 *  - builds are keyed by lane and use equipment ids that are resolved to names through /academy/equipment.
 *
 * MLBBDex's own public JSON API only has heroes, items, patches and a rankings route, so it cannot
 * replace this source for counters and builds. Tiers use MLBBDex's published formula:
 * score = win rate + a quarter of the ban rate.
 */
class MobaMetaRepository(
    private val context: Context,
    /** True for the daily background sync: always ask the server instead of using the saved copy. */
    private val alwaysFresh: Boolean = false
) {

    private val diskDir: File by lazy { File(context.applicationContext.filesDir, "meta_cache").apply { mkdirs() } }
    private val diskTtlMs = 26L * 60L * 60L * 1000L
    /** Builds, items, combos and hero pages change rarely, so the saved copy is reused for a week. */
    private val guideTtlMs = 7L * 24L * 60L * 60L * 1000L

    private fun diskFile(path: String): File =
        File(diskDir, "${path.hashCode().toUInt().toString(16)}_${path.length}.json")

    private val api: MobaMetaApi by lazy {
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header("Accept", "application/json")
                    .header("User-Agent", "MOBACompanionAndroid/1.0")
                    .build()
                chain.proceed(req)
            }
            .addInterceptor(RateLimitInterceptor(maxRetries = 2))
            .build()
        Retrofit.Builder()
            .baseUrl("https://arena.rone.dev/")
            .client(okHttp)
            .build()
            .create(MobaMetaApi::class.java)
    }

    private val baseUrls = BASE_URLS

    companion object {
        private val BASE_URLS = listOf(
            "https://arena.fastapicloud.dev/api",
            "https://arena.rone.dev/api",
            "https://arena-hv.fastapicloud.dev/api"
        )

        /**
         * Each mirror gets its own queue: up to 4 requests at once (a hero page needs 5 to 7), at least
         * 100 ms apart, so opening heroes quickly doesn't flood the server.
         */
        fun declareRequestLimits() {
            BASE_URLS.forEach { url ->
                RequestGates.declare(java.net.URI(url).host, RequestPolicy(minIntervalMs = 100L, maxInFlight = 4))
            }
        }
    }

    /** Mirrors in the order to try them: the one that answered last time first, so a dead mirror costs one wait, not one per request. */
    private fun mirrorsInOrder(): List<String> {
        val good = lastGoodBase
        return if (good == null) baseUrls else listOf(good) + (baseUrls - good)
    }

    @Volatile private var lastGoodBase: String? = null

    private class Timed<T>(val atMs: Long, val value: T)

    private val ttlMs = 30 * 60 * 1000L
    private var profilesCache: Timed<Map<Int, HeroProfile>>? = null
    private var equipmentCache: Timed<Map<Int, EquipInfo>>? = null
    private val rankCache = ConcurrentHashMap<String, Timed<List<MetaHeroStats>>>()

    private data class HeroProfile(
        val id: Int,
        val name: String,
        val icon: String,
        val roles: List<String>,
        val lanes: List<String>,
        val strong: List<Int>,
        val weak: List<Int>,
        val assist: List<Int>
    )

    private data class EquipInfo(val id: Int, val name: String, val icon: String)

    private fun fresh(atMs: Long) = System.currentTimeMillis() - atMs < ttlMs

    // ------------------------------------------------------------------ http

    /**
     * Every answer is also saved on the phone. A saved copy younger than 26 hours is used straight away
     * (instant screens), a stale copy is used when the network fails (works offline), and
     * [cacheOnly] reads the saved copy of any age so a screen can open before the network answers.
     */
    private suspend fun getJson(
        path: String,
        forceNetwork: Boolean = false,
        cacheOnly: Boolean = false
    ): JSONObject = withContext(Dispatchers.IO) {
        val file = diskFile(path)
        if (cacheOnly) {
            if (file.exists()) runCatching { return@withContext JSONObject(file.readText()) }
            throw IllegalStateException("Nothing saved on this phone yet")
        }
        // Esports schedules change quickly; honor the upstream five-minute refresh cadence.
        val effectiveDiskTtlMs = when {
            path.startsWith("/esports/") -> 5L * 60L * 1000L
            path.startsWith("/heroes/rank") -> diskTtlMs
            else -> guideTtlMs
        }
        if (!forceNetwork && !alwaysFresh && file.exists() &&
            System.currentTimeMillis() - file.lastModified() < effectiveDiskTtlMs
        ) {
            runCatching { return@withContext JSONObject(file.readText()) }
        }
        var last: Exception? = null
        for (base in mirrorsInOrder()) {
            try {
                val raw = api.get(base + path).string()
                val json = JSONObject(raw)
                if (json.optInt("code", 0) != 0) {
                    throw IllegalStateException(json.optString("message", "The MLBB data service reported an error"))
                }
                lastGoodBase = base
                runCatching { file.writeText(raw) }
                return@withContext json
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                last = e
            }
        }
        // offline or the server is down: use the saved copy, however old
        if (file.exists()) runCatching { return@withContext JSONObject(file.readText()) }
        throw last ?: IllegalStateException("The MLBB data service did not answer")
    }

    private fun JSONArray?.objects(): List<JSONObject> {
        if (this == null) return emptyList()
        val out = ArrayList<JSONObject>()
        for (i in 0 until length()) optJSONObject(i)?.let { out.add(it) }
        return out
    }

    private fun JSONObject.records(): List<JSONObject> =
        optJSONObject("data")?.optJSONArray("records").objects()

    private fun JSONArray?.ints(): List<Int> {
        if (this == null) return emptyList()
        val out = ArrayList<Int>()
        for (i in 0 until length()) {
            val v = optInt(i, 0)
            if (v > 0) out.add(v)
        }
        return out
    }

    // ------------------------------------------------------------ profiles

    private fun normalizeLane(title: String): String {
        val t = title.lowercase(Locale.US)
        return when {
            t.contains("exp") -> "EXP"
            t.contains("mid") -> "Mid"
            t.contains("gold") -> "Gold"
            t.contains("jungle") -> "Jungle"
            t.contains("roam") -> "Roam"
            else -> title.trim()
        }
    }

    private fun laneParam(lane: String): String = lane.lowercase(Locale.US)

    private suspend fun loadProfiles(force: Boolean, cacheOnly: Boolean = false): Map<Int, HeroProfile> {
        profilesCache?.let { if (!force && fresh(it.atMs)) return it.value }
        val json = getJson("/heroes/positions?size=300&index=1&lang=en", forceNetwork = force, cacheOnly = cacheOnly)
        val map = LinkedHashMap<Int, HeroProfile>()
        for (rec in json.records()) {
            val data = rec.optJSONObject("data") ?: continue
            val id = data.optInt("hero_id", -1)
            if (id <= 0) continue
            val hero = data.optJSONObject("hero")?.optJSONObject("data") ?: continue
            val name = hero.optString("name").trim()
            if (name.isBlank()) continue
            val roles = hero.optJSONArray("sortid").objects()
                .mapNotNull { it.optJSONObject("data")?.optString("sort_title")?.takeIf { t -> t.isNotBlank() } }
                .map { r -> r.replaceFirstChar { c -> c.uppercase() } }
                .distinct()
            val lanes = hero.optJSONArray("roadsort").objects()
                .mapNotNull { it.optJSONObject("data")?.optString("road_sort_title")?.takeIf { t -> t.isNotBlank() } }
                .map { normalizeLane(it) }
                .distinct()
            val relation = data.optJSONObject("relation")
            map[id] = HeroProfile(
                id = id,
                name = name,
                icon = hero.optString("smallmap"),
                roles = roles,
                lanes = lanes,
                strong = relation?.optJSONObject("strong")?.optJSONArray("target_hero_id").ints(),
                weak = relation?.optJSONObject("weak")?.optJSONArray("target_hero_id").ints(),
                assist = relation?.optJSONObject("assist")?.optJSONArray("target_hero_id").ints()
            )
        }
        if (map.isEmpty()) throw IllegalStateException("The hero list came back empty")
        if (!cacheOnly) profilesCache = Timed(System.currentTimeMillis(), map)
        return map
    }

    private val equipmentLock = Mutex()

    private suspend fun loadEquipment(): Map<Int, EquipInfo> = equipmentLock.withLock {
        equipmentCache?.let { if (fresh(it.atMs)) return@withLock it.value }
        val json = getJson("/academy/equipment?size=400&index=1&lang=en")
        val map = HashMap<Int, EquipInfo>()
        for (rec in json.records()) {
            val d = rec.optJSONObject("data") ?: continue
            val id = d.optInt("equipid", -1)
            val name = d.optString("equipname").trim()
            if (id > 0 && name.isNotBlank()) map[id] = EquipInfo(id, name, d.optString("equipicon"))
        }
        equipmentCache = Timed(System.currentTimeMillis(), map)
        map
    }

    // ---------------------------------------------------------------- rank

    private class RawRate(
        val id: Int,
        val name: String,
        val icon: String,
        val win: Double,
        val pick: Double,
        val ban: Double
    )

    /**
     * Rank list for the chosen rank filter (last 7 days), with roles and lanes attached.
     * [catalog] is accepted for API compatibility and is not needed any more.
     */
    suspend fun fetchMetaHeroStats(
        rank: MetaRankFilter,
        @Suppress("UNUSED_PARAMETER") catalog: List<SkinCatalogItem>,
        forceRefresh: Boolean = false,
        cacheOnly: Boolean = false
    ): Result<List<MetaHeroStats>> = runCatching {
        val key = rank.apiParam
        rankCache[key]?.let { if (!forceRefresh && fresh(it.atMs)) return@runCatching it.value }

        // The hero list (roles and lanes) and the rank list load at the same time
        val (profiles, json) = coroutineScope {
            val profilesD = async { runCatching { loadProfiles(forceRefresh, cacheOnly) }.getOrDefault(emptyMap()) }
            val rankD = async {
                getJson(
                    "/heroes/rank?days=7&rank=${rank.apiParam}&sort_field=win_rate&sort_order=desc&size=200&index=1&lang=en",
                    forceNetwork = forceRefresh,
                    cacheOnly = cacheOnly
                )
            }
            profilesD.await() to rankD.await()
        }

        val raws = ArrayList<RawRate>()
        for (rec in json.records()) {
            val d = rec.optJSONObject("data") ?: continue
            val id = d.optInt("main_heroid", -1)
            val mainData = d.optJSONObject("main_hero")?.optJSONObject("data")
            val name = mainData?.optString("name").orEmpty().ifBlank { profiles[id]?.name.orEmpty() }
            if (id <= 0 || name.isBlank()) continue
            val win = d.optDouble("main_hero_win_rate", Double.NaN)
            val pick = d.optDouble("main_hero_appearance_rate", Double.NaN)
            val ban = d.optDouble("main_hero_ban_rate", Double.NaN)
            if (win.isNaN() || pick.isNaN() || ban.isNaN() || win <= 0.0) continue
            raws.add(
                RawRate(
                    id = id,
                    name = name,
                    icon = mainData?.optString("head").orEmpty().ifBlank { profiles[id]?.icon.orEmpty() },
                    win = win,
                    pick = pick,
                    ban = ban
                )
            )
        }
        if (raws.isEmpty()) throw IllegalStateException("No hero statistics were returned for ${rank.label}")

        // The API returns fractions (0.44). Guard in case a mirror ever returns percentages.
        val factor = if ((raws.maxOfOrNull { it.win } ?: 0.0) > 1.5) 1.0 else 100.0

        val scored = raws.map { r ->
            val win = r.win * factor
            val ban = (r.ban * factor).coerceIn(0.0, 100.0)
            val pick = (r.pick * factor).coerceIn(0.0, 100.0)
            Triple(r, win, win + 0.25 * ban) to Pair(pick, ban)
        }.sortedByDescending { it.first.third }

        val total = scored.size
        val result = scored.mapIndexed { index, (head, pb) ->
            val (r, win, score) = head
            val (pick, ban) = pb
            val share = (index + 1).toDouble() / total
            val grade = when {
                share <= 0.135 -> MetaTierGrade.S_PLUS
                share <= 0.263 -> MetaTierGrade.S
                share <= 0.511 -> MetaTierGrade.A
                share <= 0.827 -> MetaTierGrade.B
                else -> MetaTierGrade.C
            }
            val profile = profiles[r.id]
            MetaHeroStats(
                heroId = r.id.toString(),
                slug = r.name.lowercase(Locale.US).filter { it.isLetterOrDigit() },
                heroName = r.name,
                roles = profile?.roles.orEmpty(),
                lane = profile?.lanes?.joinToString(" / ").orEmpty(),
                rankTier = rank.label,
                pickRatePct = pick,
                banRatePct = ban,
                winRatePct = win,
                tierGrade = grade,
                tierScore = score,
                iconUrl = r.icon
            )
        }
        if (!cacheOnly) rankCache[key] = Timed(System.currentTimeMillis(), result)
        result
    }

    // -------------------------------------------------------- academy catalog

    /**
     * Loads the official-in-game reference data exposed by the independent Rone Arena API.
     * Each endpoint is cached by getJson(), and stale saved data remains available offline.
     */
    suspend fun fetchAcademyCatalog(forceRefresh: Boolean = false): Result<List<AcademyCatalogEntry>> = runCatching {
        coroutineScope {
            val itemsD = async { getJson("/academy/equipment/expanded?size=250&index=1&lang=en", forceNetwork = forceRefresh) }
            val spellsD = async { getJson("/academy/spells?size=100&index=1&lang=en", forceNetwork = forceRefresh) }
            val emblemsD = async { getJson("/academy/emblems?size=200&index=1&lang=en", forceNetwork = forceRefresh) }
            val entries = ArrayList<AcademyCatalogEntry>()

            itemsD.await().records().forEach { rec ->
                val d = rec.optJSONObject("data") ?: return@forEach
                val name = d.optString("equipname").trim()
                if (name.isBlank()) return@forEach
                val description = stripMarkup(d.optString("equipskilldesc"))
                val stats = stripMarkup(d.optString("equiptips"))
                entries.add(AcademyCatalogEntry(
                    id = d.optString("equipid", rec.optString("id")),
                    name = name,
                    category = d.optString("equiptypename").ifBlank { "Item" },
                    iconUrl = d.optString("equipicon"),
                    subtitle = stats,
                    description = description
                ))
            }

            spellsD.await().records().forEach { rec ->
                val d = rec.optJSONObject("data") ?: return@forEach
                val nested = d.optJSONObject("__data")
                val name = nested?.optString("skillname").orEmpty().ifBlank { d.optString("skillname") }.trim()
                if (name.isBlank()) return@forEach
                entries.add(AcademyCatalogEntry(
                    id = d.optString("battleskillid", rec.optString("id")),
                    name = name,
                    category = "Battle Spell",
                    iconUrl = nested?.optString("skillicon").orEmpty().ifBlank { d.optString("skillicon") },
                    subtitle = d.optString("skillshortdesc"),
                    description = stripMarkup(nested?.optString("skilldesc").orEmpty().ifBlank { d.optString("skilldesc") })
                ))
            }

            emblemsD.await().records().forEach { rec ->
                val d = rec.optJSONObject("data") ?: return@forEach
                val skill = d.optJSONObject("emblemskill") ?: JSONObject()
                val name = skill.optString("skillname").trim()
                if (name.isBlank()) return@forEach
                entries.add(AcademyCatalogEntry(
                    id = d.optString("giftid", rec.optString("id")),
                    name = name,
                    category = "Emblem Talent",
                    iconUrl = skill.optString("skillicon"),
                    subtitle = "Tier ${d.optString("gifttiers", "—")}",
                    description = stripMarkup(skill.optString("skilldesc").ifBlank { skill.optString("skilldescemblem") })
                ))
            }
            if (entries.isEmpty()) throw IllegalStateException("The academy catalog returned no entries")
            entries.distinctBy { "${it.category}:${it.id}" }.sortedWith(compareBy({ it.category }, { it.name }))
        }
    }

    // ------------------------------------------------------------- esports

    /**
     * Fetches a league's published schedule and standings. These are public league
     * records served by Rone Arena; match scores remain null until the league publishes them.
     */
    suspend fun fetchEsportsOverview(league: String, forceRefresh: Boolean = false): Result<EsportsOverview> = runCatching {
        val code = league.lowercase(Locale.US).takeIf { it in setOf("id", "ph", "my", "kh") }
            ?: throw IllegalArgumentException("Unsupported league")
        coroutineScope {
            val scheduleD = async { getJson("/esports/$code/schedule?lang=en", forceNetwork = forceRefresh) }
            val standingsD = async { getJson("/esports/$code/standings", forceNetwork = forceRefresh) }
            val schedule = scheduleD.await()
            val standingsJson = standingsD.await()
            val scheduleData = schedule.optJSONObject("data") ?: schedule
            val matches = ArrayList<EsportsMatch>()
            val weeks = scheduleData.optJSONArray("weeks")
            if (weeks != null) {
                for (wi in 0 until weeks.length()) {
                    val week = weeks.optJSONObject(wi) ?: continue
                    val days = week.optJSONArray("days") ?: continue
                    for (di in 0 until days.length()) {
                        val day = days.optJSONObject(di) ?: continue
                        val dayLabel = day.optString("label", "Week ${week.optInt("week", wi + 1)}")
                        val dayMatches = day.optJSONArray("matches") ?: continue
                        for (mi in 0 until dayMatches.length()) {
                            val m = dayMatches.optJSONObject(mi) ?: continue
                            val t1 = m.optJSONObject("team1") ?: JSONObject()
                            val t2 = m.optJSONObject("team2") ?: JSONObject()
                            matches.add(EsportsMatch(
                                league = code.uppercase(Locale.US), dateLabel = dayLabel,
                                startAt = m.optString("start_at"), localTime = m.optString("local_time"),
                                team1 = t1.optString("name", "TBD"), team2 = t2.optString("name", "TBD"),
                                score1 = if (m.isNull("score1")) null else m.optInt("score1"),
                                score2 = if (m.isNull("score2")) null else m.optInt("score2"),
                                bestOf = m.optInt("best_of", 3), status = m.optString("status", "scheduled"),
                                round = m.optString("round"), matchId = if (m.isNull("match_id")) "" else m.optString("match_id")
                            ))
                        }
                    }
                }
            }
            val standingsData = standingsJson.optJSONObject("data") ?: standingsJson
            val rows = standingsData.optJSONArray("standings") ?: standingsData.optJSONArray("records")
            val standings = ArrayList<EsportsStanding>()
            if (rows != null) for (i in 0 until rows.length()) {
                val row = rows.optJSONObject(i) ?: continue
                val team = row.optJSONObject("team") ?: JSONObject()
                val matchWl = row.optJSONObject("match_wl") ?: JSONObject()
                val gameWl = row.optJSONObject("game_wl") ?: JSONObject()
                val name = team.optString("name").ifBlank { row.optString("name") }
                if (name.isBlank()) continue
                standings.add(EsportsStanding(
                    rank = row.optInt("rank", i + 1), teamName = name,
                    fullName = team.optString("full_name", name), matchPoints = row.optInt("match_point"),
                    wins = matchWl.optInt("win"), losses = matchWl.optInt("lose"),
                    netGameWins = row.optInt("net_game_win"),
                    gamesWon = gameWl.optInt("win"), gamesLost = gameWl.optInt("lose")
                ))
            }
            if (matches.isEmpty() && standings.isEmpty()) {
                throw IllegalStateException("No published schedule or standings are available for ${code.uppercase(Locale.US)} right now")
            }
            EsportsOverview(code.uppercase(Locale.US), matches, standings)
        }
    }

    // -------------------------------------------------------------- detail

    private fun headOf(sub: JSONObject): String {
        val d = sub.optJSONObject("hero")?.optJSONObject("data")
        val direct = d?.optString("head").orEmpty()
        if (direct.isNotBlank()) return direct
        return d?.optJSONObject("hero")?.optJSONObject("data")?.optString("head").orEmpty()
    }

    private fun matchups(
        array: JSONArray?,
        profiles: Map<Int, HeroProfile>,
        ascending: Boolean,
        noteFor: (Double) -> String
    ): List<HeroCounterMatchup> {
        val subs = array.objects()
        val enough = subs.filter { it.optDouble("hero_appearance_rate", 1.0) >= 0.0005 }
        val pool = if (enough.size >= 3) enough else subs
        return pool
            .sortedBy { if (ascending) it.optDouble("increase_win_rate", 0.0) else -it.optDouble("increase_win_rate", 0.0) }
            .take(6)
            .mapNotNull { sub ->
                val id = sub.optInt("heroid", -1)
                if (id <= 0) return@mapNotNull null
                val delta = sub.optDouble("increase_win_rate", 0.0) * 100.0
                HeroCounterMatchup(
                    heroId = id.toString(),
                    heroName = profiles[id]?.name ?: "Hero $id",
                    winRatePct = sub.optDouble("hero_win_rate", 0.0) * 100.0,
                    deltaWinRatePct = delta,
                    note = noteFor(delta),
                    iconUrl = headOf(sub).ifBlank { profiles[id]?.icon.orEmpty() }
                )
            }
    }

    private fun stripMarkup(text: String): String =
        text.replace(Regex("<[^>]*>"), "").replace(Regex("\\s+"), " ").trim()

    private fun parseBuildGuides(
        json: JSONObject,
        lane: String,
        equipment: Map<Int, EquipInfo>,
        skillOrder: String
    ): List<HeroBuildGuide> {
        val builds = json.records().firstOrNull()?.optJSONObject("data")?.optJSONArray("build").objects()
            .sortedByDescending { it.optDouble("build_pick_rate", 0.0) }
            .take(2)
        return builds.mapIndexedNotNull { index, b ->
            val items = b.optJSONArray("equipid").ints().mapNotNull { eid ->
                equipment[eid]?.let { HeroBuildItem(name = it.name, category = "", iconUrl = it.icon) }
            }
            if (items.isEmpty()) return@mapIndexedNotNull null
            val emblemData = b.optJSONObject("emblem")?.optJSONObject("data")
            val emblemName = emblemData?.optString("emblemname").orEmpty()
            val emblemAttr = emblemData?.optJSONObject("emblemattr")?.optString("emblemattr").orEmpty()
                .lines().firstOrNull { it.isNotBlank() }.orEmpty()
            val spell = b.optJSONObject("battleskill")?.optJSONObject("data")?.optJSONObject("__data")
            val pickShare = b.optDouble("build_pick_rate", 0.0) * 100.0
            HeroBuildGuide(
                title = if (index == 0) "Most played build" else "Alternative build",
                laneRole = lane,
                proWinRatePct = b.optDouble("build_win_rate", 0.0) * 100.0,
                emblemSet = listOf(emblemName, emblemAttr).filter { it.isNotBlank() }.joinToString(" "),
                battleSpell = spell?.optString("skillname").orEmpty().ifBlank { "n/a" },
                skillPriority = skillOrder,
                items = items,
                comboTip = buildString {
                    append("Played in %.1f%% of this hero's %s games.".format(pickShare, lane))
                    if (skillOrder.isNotBlank()) append(" Suggested skill order: $skillOrder.")
                },
                spellIconUrl = spell?.optString("skillicon").orEmpty()
            )
        }
    }

    private data class SpellInfo(val name: String, val icon: String)

    private suspend fun loadSpells(): Map<Int, SpellInfo> =
        getJson("/academy/spells?size=100&index=1&lang=en").records().mapNotNull { rec ->
            val d = rec.optJSONObject("data") ?: return@mapNotNull null
            val nested = d.optJSONObject("__data")
            val id = d.optInt("battleskillid", -1)
            val name = nested?.optString("skillname").orEmpty().ifBlank { d.optString("skillname") }
            if (id <= 0 || name.isBlank()) return@mapNotNull null
            id to SpellInfo(name, nested?.optString("skillicon").orEmpty().ifBlank { d.optString("skillicon") })
        }.toMap()

    /**
     * The stats builds only list 3 core items. Player guides list all 6, so take the most popular
     * complete one for this hero.
     */
    private suspend fun fetchPlayerGuide(id: Int, lane: String, equipment: Map<Int, EquipInfo>): HeroBuildGuide? {
        val json = getJson("/academy/heroes/$id/recommended?size=20&index=1&order=desc&lang=en")
        val spells = runCatching { loadSpells() }.getOrDefault(emptyMap())
        return json.records().mapNotNull { rec ->
            val post = rec.optJSONObject("data") ?: return@mapNotNull null
            val guide = post.optJSONObject("data") ?: return@mapNotNull null
            val items = guide.optJSONArray("equips").objects()
                .map { set ->
                    set.optJSONArray("equip_ids").ints().mapNotNull { eid ->
                        equipment[eid]?.let { HeroBuildItem(name = it.name, category = "", iconUrl = it.icon) }
                    }
                }
                .firstOrNull { it.size >= 6 } ?: return@mapNotNull null
            val spell = spells[guide.optJSONObject("spell")?.optInt("spell_id", -1) ?: -1]
            val title = stripMarkup(guide.optString("title")).ifBlank { "Player build" }
            val popularity = post.optJSONObject("dynamic")?.optDouble("hot", 0.0) ?: 0.0
            popularity to HeroBuildGuide(
                title = title,
                laneRole = lane,
                proWinRatePct = null,
                emblemSet = "",
                battleSpell = spell?.name.orEmpty(),
                skillPriority = "",
                items = items.take(6),
                comboTip = "Full 6-item build written by a player.",
                spellIconUrl = spell?.icon.orEmpty()
            )
        }.maxByOrNull { it.first }?.second
    }

    /** Builds for one hero's main lane, used by the Builds list (much lighter than the full detail page). */
    suspend fun fetchHeroBuilds(hero: MetaHeroStats): Result<List<HeroBuildGuide>> = runCatching {
        val id = hero.heroId.toIntOrNull() ?: throw IllegalStateException("Unknown hero")
        val rank = MetaRankFilter.entries.firstOrNull { it.label == hero.rankTier }?.apiParam ?: "all"
        val lane = hero.lane.split(" / ").firstOrNull { it.isNotBlank() }
            ?: loadProfiles(false)[id]?.lanes?.firstOrNull()
            ?: return@runCatching emptyList()
        val equipment = loadEquipment()
        val core = runCatching {
            parseBuildGuides(
                getJson("/academy/heroes/$id/builds?lane=${laneParam(lane)}&rank=$rank&size=1&index=1&lang=en"),
                lane, equipment, ""
            )
        }
        val full = runCatching { fetchPlayerGuide(id, lane, equipment) }
        val builds = listOfNotNull(full.getOrNull()) + core.getOrDefault(emptyList())
        // Report a failure instead of "no build" when nothing could be downloaded.
        if (builds.isEmpty()) (core.exceptionOrNull() ?: full.exceptionOrNull())?.let { throw it }
        builds
    }

    suspend fun fetchSkillCombos(heroId: String): Result<List<SkillCombo>> = runCatching {
        val id = heroId.toIntOrNull() ?: throw IllegalStateException("Unknown hero")
        getJson("/heroes/$id/skill-combos?size=20&index=1&lang=en").records().mapNotNull { rec ->
            val d = rec.optJSONObject("data") ?: return@mapNotNull null
            val icons = d.optJSONArray("skill_id").objects().mapNotNull { skill ->
                skill.optString("skillicon")
                    .ifBlank { skill.optJSONObject("data")?.optString("skillicon").orEmpty() }
                    .takeIf { it.isNotBlank() }
            }
            val description = stripMarkup(d.optString("desc"))
            if (icons.isEmpty() && description.isBlank()) return@mapNotNull null
            SkillCombo(d.optString("title").ifBlank { "Combo" }, description, icons)
        }
    }

    /** Every listed counter and teammate for one hero, for the Team Builder. */
    suspend fun fetchHeroNode(hero: MetaHeroStats): Result<com.example.model.HeroNode> = runCatching {
        val id = hero.heroId.toIntOrNull() ?: throw IllegalStateException("Unknown hero")
        val rank = MetaRankFilter.entries.firstOrNull { it.label == hero.rankTier }?.apiParam ?: "all"
        suspend fun deltas(kind: String): Map<String, Double> =
            getJson("/heroes/$id/$kind?days=7&rank=$rank&size=1&index=1&lang=en")
                .records().firstOrNull()?.optJSONObject("data")?.optJSONArray("sub_hero").objects()
                .associate { it.optInt("heroid").toString() to it.optDouble("increase_win_rate", 0.0) * 100.0 }
        com.example.model.HeroNode(
            hero.heroId, hero.heroName, hero.lane.split(" / ").toSet(),
            hero.winRatePct, hero.pickRatePct, deltas("counters"), deltas("compatibility")
        )
    }

    /** Raw published details of one pro match: games, players, heroes and items. */
    suspend fun fetchMatchJson(league: String, matchId: String): Result<org.json.JSONObject> = runCatching {
        getJson("/esports/${league.lowercase(Locale.US)}/matches/$matchId")
    }

    suspend fun fetchHeroMetaDetail(
        hero: MetaHeroStats,
        @Suppress("UNUSED_PARAMETER") catalog: List<SkinCatalogItem>
    ): Result<HeroMetaDetail> = runCatching {
        val id = hero.heroId.toIntOrNull() ?: throw IllegalStateException("Unknown hero")
        val rank = MetaRankFilter.entries.firstOrNull { it.label == hero.rankTier }?.apiParam ?: "all"

        coroutineScope {
            val profilesD = async { runCatching { loadProfiles(false) }.getOrDefault(emptyMap()) }
            val equipD = async { runCatching { loadEquipment() }.getOrDefault(emptyMap()) }
            val detailD = async { runCatching { getJson("/heroes/$id?size=1&index=1&lang=en") }.getOrNull() }
            val countersD = async {
                runCatching { getJson("/heroes/$id/counters?days=7&rank=$rank&size=1&index=1&lang=en") }.getOrNull()
            }
            val compatD = async {
                runCatching { getJson("/heroes/$id/compatibility?days=7&rank=$rank&size=1&index=1&lang=en") }.getOrNull()
            }

            val profiles = profilesD.await()
            val equipment = equipD.await()
            val lanes = profiles[id]?.lanes?.ifEmpty { null } ?: hero.lane.split(" / ").filter { it.isNotBlank() }

            val buildDs = lanes.take(2).map { lane ->
                async {
                    lane to runCatching {
                        getJson("/academy/heroes/$id/builds?lane=${laneParam(lane)}&rank=$rank&size=1&index=1&lang=en")
                    }.getOrNull()
                }
            }

            val detailJson = detailD.await()
            val countersJson = countersD.await()
            val compatJson = compatD.await()

            // ---- hero profile text
            val heroData = detailJson?.records()?.firstOrNull()?.optJSONObject("data")
                ?.optJSONObject("hero")?.optJSONObject("data")
            val specialities = heroData?.optJSONArray("speciality")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
            }.orEmpty()
            val skillTags = ArrayList<String>()
            val skillSummary = ArrayList<Pair<String, String>>()
            heroData?.optJSONArray("heroskilllist").objects().forEach { set ->
                set.optJSONArray("skilllist").objects().forEach { skill ->
                    skill.optJSONArray("skilltag").objects().forEach { tag ->
                        tag.optString("tagname").takeIf { it.isNotBlank() }?.let { skillTags.add(it) }
                    }
                    val sName = skill.optString("skillname")
                    val sDesc = stripMarkup(skill.optString("skilldesc"))
                    if (sName.isNotBlank() && sDesc.isNotBlank() && skillSummary.size < 5) {
                        skillSummary.add(sName to (if (sDesc.length > 190) sDesc.take(187) + "..." else sDesc))
                    }
                }
            }

            // ---- official relation notes
            val officialNotes = ArrayList<Pair<String, String>>()
            val relation = detailJson?.records()?.firstOrNull()?.optJSONObject("data")?.optJSONObject("relation")
            fun relationNote(label: String, key: String) {
                val desc = stripMarkup(relation?.optJSONObject(key)?.optString("desc").orEmpty())
                if (desc.isNotBlank()) officialNotes.add(label to desc)
            }
            relationNote("Strong against", "strong")
            relationNote("Weak against", "weak")
            relationNote("Works well with", "assist")

            // ---- matchups
            val counterData = countersJson?.records()?.firstOrNull()?.optJSONObject("data")
            val counteredBy = matchups(counterData?.optJSONArray("sub_hero"), profiles, ascending = false) {
                "+%.1f pts win rate against ${hero.heroName}".format(it)
            }
            val strongAgainst = matchups(counterData?.optJSONArray("sub_hero_last"), profiles, ascending = true) {
                "%.1f pts win rate when facing ${hero.heroName}".format(it)
            }
            val compatData = compatJson?.records()?.firstOrNull()?.optJSONObject("data")
            val synergies = matchups(compatData?.optJSONArray("sub_hero"), profiles, ascending = false) {
                "+%.1f pts win rate when paired".format(it)
            }

            // ---- builds
            val skillOrder = heroData?.optString("recommendlevellabel").orEmpty()
            val guides = ArrayList<HeroBuildGuide>()
            runCatching { fetchPlayerGuide(id, lanes.firstOrNull().orEmpty(), equipment) }.getOrNull()
                ?.let { guides.add(it) }
            buildDs.forEach { deferred ->
                val (lane, json) = deferred.await()
                if (json != null) guides.addAll(parseBuildGuides(json, lane, equipment, skillOrder))
            }

            // ---- counter build (rule based) with icons from the equipment list
            val plan = CounterBuildAdvisor.plan(
                heroName = hero.heroName,
                roles = hero.roles.ifEmpty { profiles[id]?.roles.orEmpty() },
                specialities = specialities,
                skillTags = skillTags
            )
            val equipByName = equipment.values.associateBy { it.name.lowercase(Locale.US) }
            val plannedWithIcons = CounterBuildPlan(
                headline = plan.headline,
                traits = plan.traits,
                note = plan.note,
                items = plan.items.map { item: CounterBuildItem ->
                    item.copy(iconUrl = equipByName[item.name.lowercase(Locale.US)]?.icon.orEmpty())
                }
            )

            if (counteredBy.isEmpty() && strongAgainst.isEmpty() && synergies.isEmpty() &&
                guides.isEmpty() && skillSummary.isEmpty() && detailJson == null
            ) {
                throw IllegalStateException("Could not load details for ${hero.heroName} right now.")
            }

            HeroMetaDetail(
                heroStats = hero,
                strongAgainst = strongAgainst,
                counteredBy = counteredBy,
                synergies = synergies,
                buildGuides = guides,
                skillSummary = skillSummary,
                counterBuild = plannedWithIcons,
                officialNotes = officialNotes
            )
        }
    }
}
