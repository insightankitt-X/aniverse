package app.aniverse.local.domain.repository

import app.aniverse.local.domain.model.AudioLanguage
import app.aniverse.local.domain.model.Episode
import app.aniverse.local.domain.model.Series

/** Everything the player needs to turn an episode id into something playable. */
data class EpisodeContext(
    val series: Series,
    val episode: Episode,
    val queue: List<Episode>,
) {
    val next: Episode? get() = queue.getOrNull(queue.indexOfFirst { it.id == episode.id } + 1)
}

interface PlayerSource {
    suspend fun context(episodeId: Long): EpisodeContext?

    suspend fun videos(context: EpisodeContext): Result<List<PlayableVideo>>

    /** The audio variant last chosen for this series, if any. */
    suspend fun preferredAudio(seriesId: Long): AudioLanguage?

    /** Remembers a per-series choice; null clears it and falls back to the global preference. */
    suspend fun rememberPreferredAudio(seriesId: Long, language: AudioLanguage?)
}
