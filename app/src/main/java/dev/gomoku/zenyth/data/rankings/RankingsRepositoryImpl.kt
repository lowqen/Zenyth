package dev.gomoku.zenyth.data.rankings

import dev.gomoku.zenyth.core.common.IoDispatcher
import dev.gomoku.zenyth.core.model.OpeningRanking
import dev.gomoku.zenyth.core.model.PlayerRef
import dev.gomoku.zenyth.core.model.RankingFilter
import dev.gomoku.zenyth.core.model.ShapeFreqRow
import dev.gomoku.zenyth.data.explorer.MyGames
import dev.gomoku.zenyth.domain.rankings.FreqAnalyzer
import dev.gomoku.zenyth.domain.rankings.FreqBundle
import dev.gomoku.zenyth.domain.repository.RankingsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RankingsRepositoryImpl @Inject constructor(
    private val freqStore: FreqStore,
    private val mine: MyGames,
    @IoDispatcher private val io: CoroutineDispatcher,
) : RankingsRepository {

    /** The RenjuNet dataset, else the user's own games. */
    override val freq: StateFlow<FreqBundle?> =
        combine(freqStore.bundle, mine.data) { renjuNet, own -> renjuNet ?: own?.freq }
            .stateIn(CoroutineScope(SupervisorJob() + io), SharingStarted.Eagerly, null)

    override suspend fun restoreFreq() = freqStore.restore()

    override suspend fun clearFreq() {
        freqStore.clear()
        mine.refresh()
    }

    override suspend fun refreshOwnGames() {
        if (freqStore.bundle.value == null) mine.refresh()
    }

    override suspend fun matchPlayers(query: String): List<PlayerRef> {
        val bundle = freq.value ?: return emptyList()
        return withContext(io) { FreqAnalyzer.matchPlayers(bundle, query) }
    }

    override suspend fun matchRules(query: String): List<Int> {
        val bundle = freq.value ?: return emptyList()
        return withContext(io) { FreqAnalyzer.matchRules(bundle, query) }
    }

    override fun ruleName(index: Int): String? =
        freq.value?.rules?.getOrNull(index)

    override suspend fun openingRanking(filter: RankingFilter): OpeningRanking? {
        val bundle = freq.value ?: return null
        return withContext(io) { FreqAnalyzer.openingRanking(bundle, filter) }
    }

    override suspend fun fiveMoveRanking(filter: RankingFilter, top: Int): List<ShapeFreqRow> {
        val bundle = freq.value ?: return emptyList()
        return withContext(io) { FreqAnalyzer.fiveMoveRanking(bundle, filter, top) }
    }

}
