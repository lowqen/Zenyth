package dev.gomoku.zenyth.core.model

import dev.gomoku.zenyth.core.i18n.tr

/**
 * Where the on-device pack build has got to.
 *
 * It is a long job — 150k games read, walked twice and written back out — so
 * "working" is not one state but four, and each one has a different unit of
 * progress. Showing a single indeterminate spinner for several minutes is how a
 * working build gets mistaken for a hung one.
 */
sealed interface PackBuildState {

    data object Idle : PackBuildState

    data class Running(val phase: Phase, val done: Int, val total: Int) : PackBuildState {
        /** 0..1, or null while the total is not yet known (the read phase). */
        val fraction: Float? get() = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else null
    }

    data class Done(val games: Int, val positions: Int, val skipped: Int, val elapsedMs: Long = 0) : PackBuildState

    data class Failed(val message: String) : PackBuildState

    enum class Phase {
        /** Streaming the `.rif` off storage and into memory. */
        Reading,

        /** First walk: which positions are worth keeping. */
        Counting,

        /** Second walk: the statistics themselves. */
        Aggregating,

        /** Writing the two packs and putting them in place. */
        Writing,
        ;

        val label: String
            get() = when (this) {
                Reading -> tr("기보 파일 읽는 중", "Reading the game file", "正在读取棋谱文件", "棋譜ファイルを読み込み中")
                Counting -> tr("국면 세는 중", "Counting positions", "正在统计局面", "局面を集計中")
                Aggregating -> tr("통계 모으는 중", "Gathering statistics", "正在汇总统计", "統計をまとめています")
                Writing -> tr("데이터 저장 중", "Saving the data", "正在保存数据", "データを保存中")
            }
    }
}
