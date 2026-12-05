package app.aniverse.local

import app.aniverse.local.domain.VideoSelector
import app.aniverse.local.domain.model.AudioLanguage
import app.aniverse.local.domain.model.AudioVariant
import app.aniverse.local.domain.model.VariantEvidence
import app.aniverse.local.domain.repository.PlayableVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VideoSelectorTest {

    private fun video(
        url: String = "https://cdn.example/1080.mp4",
        quality: String = "1080p",
        audio: AudioLanguage = AudioLanguage.UNKNOWN,
        preferred: Boolean = false,
    ) = PlayableVideo(
        url = url,
        quality = quality,
        kind = "MP4",
        headers = emptyMap(),
        subtitles = emptyList(),
        audio = AudioVariant(audio, evidence = VariantEvidence.NONE),
        preferred = preferred,
    )

    @Test
    fun emptyListReturnsNull() {
        assertNull(VideoSelector.select(emptyList(), VideoSelector.Preferences()))
    }

    @Test
    fun preferredAudioWinsOverHigherQuality() {
        val sub = video(quality = "720p", audio = AudioLanguage.SUB)
        val dub = video(quality = "1080p", audio = AudioLanguage.DUB)
        val chosen = VideoSelector.select(
            listOf(dub, sub),
            VideoSelector.Preferences(audio = AudioLanguage.SUB),
        )
        assertEquals(sub, chosen)
    }

    @Test
    fun unknownVariantIsBetterThanAWrongKnownVariant() {
        val wrong = video(quality = "1080p", audio = AudioLanguage.DUB)
        val unknown = video(quality = "720p", audio = AudioLanguage.UNKNOWN)
        val chosen = VideoSelector.select(
            listOf(wrong, unknown),
            VideoSelector.Preferences(audio = AudioLanguage.SUB),
        )
        assertEquals(unknown, chosen)
    }

    @Test
    fun manualQualityBeatsAutomaticChoice() {
        val low = video(quality = "480p")
        val high = video(quality = "1080p")
        val chosen = VideoSelector.select(
            listOf(high, low),
            VideoSelector.Preferences(manualQuality = true, preferredQuality = "480p"),
        )
        assertEquals(low, chosen)
    }

    @Test
    fun missingManualQualityFallsBackToTheBestRemaining() {
        val low = video(quality = "480p")
        val high = video(quality = "1080p")
        val chosen = VideoSelector.select(
            listOf(low, high),
            VideoSelector.Preferences(manualQuality = true, preferredQuality = "2160p"),
        )
        assertEquals(high, chosen)
    }

    @Test
    fun extensionPreferredFlagBreaksAQualityTie() {
        val plain = video(quality = "720p")
        val flagged = video(quality = "720p", preferred = true)
        val chosen = VideoSelector.select(
            listOf(plain, flagged),
            VideoSelector.Preferences(),
        )
        assertEquals(flagged, chosen)
    }

    @Test
    fun httpsWinsWhenEverythingElseIsEqual() {
        val http = video(url = "http://cdn.example/720.mp4")
        val https = video(url = "https://cdn.example/720.mp4")
        val chosen = VideoSelector.select(
            listOf(http, https),
            VideoSelector.Preferences(),
        )
        assertEquals(https, chosen)
    }

    @Test
    fun tiesKeepSourceOrder() {
        val first = video(url = "https://cdn.example/a.mp4")
        val second = video(url = "https://cdn.example/b.mp4")
        val chosen = VideoSelector.select(
            listOf(first, second),
            VideoSelector.Preferences(),
        )
        assertEquals(first, chosen)
    }
}
