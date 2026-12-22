/*
 * Copyright 2026 Megurine
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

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
