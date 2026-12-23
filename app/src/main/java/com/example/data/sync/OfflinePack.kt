package com.example.data.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import coil.Coil
import com.example.data.remote.MobaMetaRepository
import com.example.model.MetaRankFilter
import com.example.ui.components.buildMlbbDiskWarmRequest
import com.example.ui.components.mlbbCompactSquareDataUrl
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

/**
 * Saves every hero's build, counters and combos, the item list and their pictures on the phone,
 * so the Meta screens open without downloading again. Runs when there is a connection, at most
 * once a week. If Android stops it half way, the next run skips what is already saved.
 */
object OfflinePack {
    const val NAME = "offline_pack"
    const val DONE = "done"
    const val TOTAL = "total"
    private const val LAST_DONE = "last_done"
    private val REPEAT_MS = TimeUnit.DAYS.toMillis(7)

    fun schedule(context: Context) {
        val last = context.getSharedPreferences(NAME, Context.MODE_PRIVATE).getLong(LAST_DONE, 0L)
        if (System.currentTimeMillis() - last < REPEAT_MS) return
        val request = OneTimeWorkRequestBuilder<OfflinePackWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, request)
    }

    internal fun markDone(context: Context) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit()
            .putLong(LAST_DONE, System.currentTimeMillis()).apply()
    }
}

class OfflinePackWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val repo = MobaMetaRepository(ctx)
        // Mythic is the rank the screen opens on. Other ranks are saved as you view them.
        val heroes = repo.fetchMetaHeroStats(MetaRankFilter.MYTHIC, emptyList()).getOrNull()
            ?: return retryOrGiveUp()

        val pictures = LinkedHashSet<String>()
        var failed = 0
        val catalog = repo.fetchAcademyCatalog()
        catalog.onSuccess { entries -> entries.forEach { pictures.add(it.iconUrl) } }
        if (catalog.isFailure) failed++

        heroes.forEachIndexed { index, hero ->
            pictures.add(hero.iconUrl)
            repo.fetchHeroBuilds(hero).onFailure { failed++ }
            repo.fetchSkillCombos(hero.heroId)
                .onSuccess { combos -> combos.forEach { pictures.addAll(it.skillIcons) } }
                .onFailure { failed++ }
            repo.fetchHeroMetaDetail(hero, emptyList()).onFailure { failed++ }
            setProgress(workDataOf(OfflinePack.DONE to index + 1, OfflinePack.TOTAL to heroes.size))
            delay(150L)
        }

        val loader = Coil.imageLoader(ctx)
        pictures.filter { it.isNotBlank() }.chunked(6).forEach { batch ->
            coroutineScope {
                batch.map { url ->
                    async { runCatching { loader.execute(buildMlbbDiskWarmRequest(ctx, mlbbCompactSquareDataUrl(url))) } }
                }.awaitAll()
            }
        }

        if (failed > 0) return retryOrGiveUp()
        OfflinePack.markDone(ctx)
        return Result.success()
    }

    private fun retryOrGiveUp(): Result = if (runAttemptCount < 3) Result.retry() else Result.failure()
}
