package moe.megurine.music.music.playback

import androidx.media3.extractor.Extractor
import androidx.media3.extractor.flac.FlacExtractor
import androidx.media3.extractor.mp3.Mp3Extractor
import androidx.media3.extractor.ogg.OggExtractor
import androidx.media3.extractor.ts.AdtsExtractor

internal enum class PlaybackFormat(
    val extensions: Set<String>,
    val mimeTypes: Set<String>,
    private val factory: () -> Extractor,
) {
    MP3(setOf("mp3"), setOf("audio/mpeg"), ::Mp3Extractor),
    FLAC(setOf("flac"), setOf("audio/flac", "audio/x-flac"), ::FlacExtractor),
    OGG(setOf("ogg", "oga", "opus"), setOf("audio/ogg", "audio/opus"), ::OggExtractor),
    AAC(setOf("aac"), setOf("audio/aac", "audio/aacp"), ::AdtsExtractor),
    ;

    fun createExtractor(): Extractor = factory()
}

internal object PlaybackFormats {
    val extensions: Set<String> = PlaybackFormat.entries.flatMap { it.extensions }.toSet()
    val mimeTypes: Set<String> = PlaybackFormat.entries.flatMap { it.mimeTypes }.toSet()

    fun createExtractors(): Array<Extractor> =
        PlaybackFormat.entries.map { it.createExtractor() }.toTypedArray()
}
