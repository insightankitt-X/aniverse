package app.aniverse.local.data.repo

import app.aniverse.local.data.db.EpisodeDao
import app.aniverse.local.data.db.ProgressDao
import app.aniverse.local.data.db.SeriesDao
import app.aniverse.local.data.db.SeriesPreferenceDao
import app.aniverse.local.data.db.SeriesPreferenceEntity
import app.aniverse.local.data.toDomain
import app.aniverse.local.domain.model.AudioLanguage
import app.aniverse.local.domain.repository.BrowseRepository
import app.aniverse.local.domain.repository.EpisodeContext
import app.aniverse.local.domain.repository.PlayableVideo
import app.aniverse.local.domain.repository.PlayerSource
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomPlayerSource @Inject constructor(
    private val episodeDao: EpisodeDao,
    private val seriesDao: SeriesDao,
    private val progressDao: ProgressDao,
    private val seriesPreferenceDao: SeriesPreferenceDao,
    private val browseRepository: BrowseRepository,
) : PlayerSource {

    override suspend fun context(episodeId: Long): EpisodeContext? {
        val episodeEntity = episodeDao.byId(episodeId) ?: return null
        val seriesEntity = seriesDao.byId(episodeEntity.seriesId) ?: return null
        val progress = progressDao.byEpisode(episodeId)
        val episode = episodeEntity.toDomain(progress = progress)
        val queue = episodeDao.forSeries(episodeEntity.seriesId).map { entity ->
            entity.toDomain(progress = progressDao.byEpisode(entity.id))
        }
        return EpisodeContext(series = seriesEntity.toDomain(), episode = episode, queue = queue)
    }

    override suspend fun videos(context: EpisodeContext): Result<List<PlayableVideo>> =
        browseRepository.videos(context.series, context.episode)

    override suspend fun preferredAudio(seriesId: Long): AudioLanguage? =
        seriesPreferenceDao.bySeries(seriesId)
            ?.let { row -> runCatching { AudioLanguage.valueOf(row.audioLanguage) }.getOrNull() }
            ?.takeIf { it != AudioLanguage.UNKNOWN }

    override suspend fun rememberPreferredAudio(seriesId: Long, language: AudioLanguage?) {
        if (seriesId <= 0L) return
        if (language == null || language == AudioLanguage.UNKNOWN) {
            seriesPreferenceDao.clear(seriesId)
        } else {
            seriesPreferenceDao.upsert(
                SeriesPreferenceEntity(
                    seriesId = seriesId,
                    audioLanguage = language.name,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }
}
