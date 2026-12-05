package app.aniverse.local.data

import app.aniverse.local.domain.model.AudioLanguage
import app.aniverse.local.domain.model.AudioVariant
import app.aniverse.local.domain.model.VariantEvidence

/**
 * Turns the many ways extensions describe audio into one [AudioVariant].
 *
 * Priority is deliberate: an explicit audio track is the only machine-readable signal, a keyword
 * in the video or hoster title is next, then the episode name, and only a dub suffix on the
 * series title is trusted last (some sources publish the dub as a separate series). Matching is
 * whole-token, so "Subaru" never becomes SUB and "Dubai" never becomes DUB.
 */
object AudioVariantDetector {

    private const val START = "(?<![a-z0-9])"
    private const val END = "(?![a-z0-9])"

    private val dub = Regex(
        START + "(dub|dubbed|english\\s+dub|eng\\s+dub|hindi\\s+dub|tamil\\s+dub|telugu\\s+dub|" +
            "spanish\\s+dub|latino|castellano|portuguese\\s+dub|português\\s+dub|french\\s+dub|german\\s+dub)" + END,
        RegexOption.IGNORE_CASE,
    )
    private val raw = Regex(START + "(raw|raws)" + END, RegexOption.IGNORE_CASE)
    private val sub = Regex(
        START + "(sub|subs|subbed|softsub|softsubs|hardsub|hardsubs|subtitled)" + END,
        RegexOption.IGNORE_CASE,
    )

    fun detect(
        seriesTitle: String? = null,
        episodeName: String? = null,
        videoTitle: String? = null,
        hosterName: String? = null,
        audioTrackTags: List<String> = emptyList(),
        extensionHint: String? = null,
    ): AudioVariant {
        detectFromTracks(audioTrackTags)?.let { return it }
        extensionHint?.let { hint ->
            variantOf(hint)?.let { return AudioVariant(it, evidence = VariantEvidence.AUDIO_TRACK) }
        }

        detectIn(videoTitle, VariantEvidence.KEYWORD)?.let { return it }
        detectIn(hosterName, VariantEvidence.KEYWORD)?.let { return it }
        detectIn(episodeName, VariantEvidence.KEYWORD)?.let { return it }

        seriesTitle?.let { title ->
            detectIn(title, VariantEvidence.SERIES_TITLE)?.let { variant ->
                if (variant.language == AudioLanguage.DUB) return variant
            }
        }
        return AudioVariant()
    }

    /** Stable key for "is this the same series with a different audio track?". */
    fun normalizeTitle(raw: String): String = raw
        .lowercase()
        // Apostrophes are dropped rather than turned into a separator, so "Journey's End" and
        // "Journeys End" produce the same key.
        .replace("'", "")
        .replace("\u2019", "")
        .replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
        .replace(
            Regex("$START(dub|dubbed|sub|subbed|raw|uncensored|season|part)$END", RegexOption.IGNORE_CASE),
            " ",
        )
        .replace(Regex("[^a-z0-9]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun detectFromTracks(tags: List<String>): AudioVariant? {
        val normalized = tags.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (normalized.isEmpty()) return null
        if (normalized.any { it.contains("dub") }) {
            return AudioVariant(AudioLanguage.DUB, normalized.first { it.contains("dub") }, VariantEvidence.AUDIO_TRACK)
        }
        val japanese = normalized.filter { isJapanese(it) }
        val foreign = normalized.filterNot { isJapanese(it) }
        if (foreign.isNotEmpty()) {
            return AudioVariant(AudioLanguage.DUB, foreign.first(), VariantEvidence.AUDIO_TRACK)
        }
        if (japanese.isNotEmpty()) {
            return AudioVariant(AudioLanguage.SUB, japanese.first(), VariantEvidence.AUDIO_TRACK)
        }
        return null
    }

    private fun isJapanese(tag: String): Boolean =
        tag == "ja" || tag.startsWith("ja-") || tag == "jpn" || tag == "japanese" || tag == "日本語"

    private fun detectIn(text: String?, evidence: VariantEvidence): AudioVariant? {
        if (text.isNullOrBlank()) return null
        dub.find(text)?.let { return AudioVariant(AudioLanguage.DUB, it.value.lowercase(), evidence) }
        raw.find(text)?.let { return AudioVariant(AudioLanguage.RAW, it.value.lowercase(), evidence) }
        sub.find(text)?.let { return AudioVariant(AudioLanguage.SUB, it.value.lowercase(), evidence) }
        return null
    }

    private fun variantOf(hint: String): AudioLanguage? = when (hint.trim().lowercase()) {
        "sub", "subbed", "softsub", "hardsub" -> AudioLanguage.SUB
        "dub", "dubbed" -> AudioLanguage.DUB
        "raw" -> AudioLanguage.RAW
        else -> null
    }
}
