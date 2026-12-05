package app.aniverse.local

import app.aniverse.local.data.AudioVariantDetector
import app.aniverse.local.domain.model.AudioLanguage
import app.aniverse.local.domain.model.VariantEvidence
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioVariantDetectorTest {

    @Test
    fun audioTrackLanguageWinsOverTitles() {
        val variant = AudioVariantDetector.detect(
            videoTitle = "1080p (Dub)",
            audioTrackTags = listOf("ja"),
        )
        assertEquals(AudioLanguage.SUB, variant.language)
        assertEquals(VariantEvidence.AUDIO_TRACK, variant.evidence)
    }

    @Test
    fun englishAudioTrackIsADub() {
        val variant = AudioVariantDetector.detect(audioTrackTags = listOf("en"))
        assertEquals(AudioLanguage.DUB, variant.language)
    }

    @Test
    fun bracketedSubKeyword() {
        assertEquals(AudioLanguage.SUB, AudioVariantDetector.detect(videoTitle = "Episode 1 [SUB]").language)
    }

    @Test
    fun parenthesisedDubKeyword() {
        assertEquals(AudioLanguage.DUB, AudioVariantDetector.detect(videoTitle = "Episode 1 (Dub)").language)
    }

    @Test
    fun softsubAndHardsubAreSubs() {
        assertEquals(AudioLanguage.SUB, AudioVariantDetector.detect(videoTitle = "Softsub 720p").language)
        assertEquals(AudioLanguage.SUB, AudioVariantDetector.detect(videoTitle = "Hardsub 720p").language)
    }

    @Test
    fun rawKeyword() {
        assertEquals(AudioLanguage.RAW, AudioVariantDetector.detect(videoTitle = "RAW 1080p").language)
    }

    @Test
    fun hosterNameIsChecked() {
        assertEquals(AudioLanguage.DUB, AudioVariantDetector.detect(hosterName = "English Dub Mirror").language)
    }

    @Test
    fun episodeNameIsCheckedWhenVideoHasNoHint() {
        assertEquals(AudioLanguage.DUB, AudioVariantDetector.detect(episodeName = "Episode 4 (Dubbed)").language)
    }

    @Test
    fun seriesTitleSuffixIsTheLastResortAndOnlyForDub() {
        assertEquals(AudioLanguage.DUB, AudioVariantDetector.detect(seriesTitle = "Frieren (English Dub)").language)
        assertEquals(AudioLanguage.UNKNOWN, AudioVariantDetector.detect(seriesTitle = "Frieren (Sub)").language)
    }

    @Test
    fun subaruIsNotASub() {
        assertEquals(AudioLanguage.UNKNOWN, AudioVariantDetector.detect(videoTitle = "Subaru Natsuki 1080p").language)
    }

    @Test
    fun dubaiIsNotADub() {
        assertEquals(AudioLanguage.UNKNOWN, AudioVariantDetector.detect(videoTitle = "Dubai Nights 720p").language)
    }

    @Test
    fun subtitleIsNotTheSubVariant() {
        assertEquals(AudioLanguage.UNKNOWN, AudioVariantDetector.detect(videoTitle = "1080p with subtitles").language)
    }

    @Test
    fun nothingRecognisedIsUnknown() {
        val variant = AudioVariantDetector.detect("Some Show", "Episode 2", "720p", "Mirror")
        assertEquals(AudioLanguage.UNKNOWN, variant.language)
        assertEquals(VariantEvidence.NONE, variant.evidence)
    }

    @Test
    fun titleNormalisationRemovesDubSuffixAndPunctuation() {
        assertEquals(
            AudioVariantDetector.normalizeTitle("Frieren: Beyond Journey's End (Dub)"),
            AudioVariantDetector.normalizeTitle("Frieren - Beyond Journeys End"),
        )
    }
}
