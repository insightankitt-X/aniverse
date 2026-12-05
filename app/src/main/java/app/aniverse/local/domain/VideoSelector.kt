package app.aniverse.local.domain

import app.aniverse.local.domain.model.AudioLanguage
import app.aniverse.local.domain.repository.PlayableVideo

/**
 * Picks the best of a source's links for the current preferences.
 *
 * Pure on purpose: the player used to rank quality numbers only, which silently ignored the
 * sub/dub choice and the extension's own `preferred` flag. Equal scores keep the source order,
 * so an extension that already sorted its list still wins ties.
 */
object VideoSelector {

    data class Preferences(
        /** null means "no opinion" (ASK); unknown variants are then still playable. */
        val audio: AudioLanguage? = null,
        val manualQuality: Boolean = false,
        val preferredQuality: String? = null,
    )

    fun select(videos: List<PlayableVideo>, preferences: Preferences): PlayableVideo? {
        if (videos.isEmpty()) return null
        return videos.maxWithOrNull { left, right ->
            score(left, preferences).compareTo(score(right, preferences))
        }
    }

    /** Exposed for tests; higher is better and the scale is deliberately coarse. */
    fun score(video: PlayableVideo, preferences: Preferences): Int {
        val audioTier = when {
            preferences.audio == null -> 1
            video.audio.language == AudioLanguage.UNKNOWN -> 1
            video.audio.language == preferences.audio -> 2
            else -> 0
        }
        val qualityRank = qualityRank(video.quality, preferences)
        return audioTier * 100_000_000 +
            (if (video.preferred) 1 else 0) * 10_000_000 +
            qualityRank * 1_000 +
            (if (video.url.startsWith("https://", ignoreCase = true)) 1 else 0)
    }

    private fun qualityRank(quality: String, preferences: Preferences): Int {
        val candidate = quality.filter { it.isDigit() }.toIntOrNull() ?: 0
        if (preferences.manualQuality && preferences.preferredQuality != null) {
            val wanted = preferences.preferredQuality.filter { it.isDigit() }.toIntOrNull()
            if (wanted != null && candidate > 0) {
                return if (candidate == wanted) 5_000 else (1_000 - kotlin.math.abs(candidate - wanted)).coerceAtLeast(0)
            }
        }
        return candidate.coerceIn(0, 4_320)
    }
}
