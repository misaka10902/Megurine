package moe.megurine.music.music

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val translation: String = "",
    val roman: String = "",
)

data class LyricResult(
    val lyric: String,
    val translation: String,
    val roman: String = "",
)

private val TIME_TAG = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

private fun parseTime(text: String): Long? {
    val m = TIME_TAG.matchAt(text, 0) ?: return null
    val minute = m.groupValues[1].toLongOrNull() ?: return null
    val second = m.groupValues[2].toLongOrNull() ?: return null

    val fractionRaw = m.groupValues[3]
    val fraction = if (fractionRaw.isEmpty()) 0L else {
        val v = fractionRaw.toLongOrNull() ?: 0L
        if (fractionRaw.length <= 2) v * (10L.pow(3 - fractionRaw.length)) else v
    }
    return minute * 60_000L + second * 1_000L + fraction
}

private fun stripTags(line: String): String =
    TIME_TAG.replace(line, "").trim()

private fun parseLrc(raw: String?): Map<Long, String> {
    if (raw.isNullOrBlank()) return emptyMap()
    val result = LinkedHashMap<Long, String>()
    raw.lineSequence().forEach { rawLine ->
        val line = rawLine.trim()
        if (line.isEmpty()) return@forEach

        val first = parseTime(line) ?: return@forEach
        val text = stripTags(line)
        val times = TIME_TAG.findAll(line).mapNotNull { m ->
            val minute = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            val second = m.groupValues[2].toLongOrNull() ?: return@mapNotNull null
            val fractionRaw = m.groupValues[3]
            val fraction = if (fractionRaw.isEmpty()) 0L else {
                val v = fractionRaw.toLongOrNull() ?: 0L
                if (fractionRaw.length <= 2) v * (10L.pow(3 - fractionRaw.length)) else v
            }
            minute * 60_000L + second * 1_000L + fraction
        }.toList()
        val keys = times.ifEmpty { listOf(first) }
        keys.forEach { t -> result[t] = text }
    }
    return result
}

/** LRC 的一行原始记录：同一行里可能带多个时间标签，展开成多条；[source] 标记来源行。 */
private data class RawLrcLine(val time: Long, val text: String, val source: Int)

private fun parseLrcLines(raw: String?): List<RawLrcLine> {
    if (raw.isNullOrBlank()) return emptyList()
    val result = ArrayList<RawLrcLine>()
    var source = 0
    raw.lineSequence().forEach { rawLine ->
        val line = rawLine.trim()
        if (line.isEmpty()) return@forEach

        val first = parseTime(line) ?: return@forEach
        val text = stripTags(line)
        val times = TIME_TAG.findAll(line).mapNotNull { m ->
            val minute = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            val second = m.groupValues[2].toLongOrNull() ?: return@mapNotNull null
            val fractionRaw = m.groupValues[3]
            val fraction = if (fractionRaw.isEmpty()) 0L else {
                val v = fractionRaw.toLongOrNull() ?: 0L
                if (fractionRaw.length <= 2) v * (10L.pow(3 - fractionRaw.length)) else v
            }
            minute * 60_000L + second * 1_000L + fraction
        }.toList()
        val keys = times.ifEmpty { listOf(first) }
        val index = source++
        keys.forEach { t -> result += RawLrcLine(t, text, index) }
    }
    return result
}

fun buildLyrics(raw: String?, translationRaw: String?, romanRaw: String? = null): List<LyricLine> {
    val main = parseLrcLines(raw)
    if (main.isEmpty()) return emptyList()
    val trans = parseLrc(translationRaw)
    val roman = parseLrc(romanRaw)

    // 同一时间点来自不同源行时，是内嵌歌词「原文一行、翻译一行」的排法：
    // 第一行原文、其余行译文。原先用 Map<时间, 文本> 存，后行会把前行覆盖掉，
    // 于是原文整段丢失、只剩译文。这里保留全部行，再按来源行拆分。
    val byTime = LinkedHashMap<Long, MutableList<RawLrcLine>>()
    main.forEach { line -> byTime.getOrPut(line.time) { ArrayList() } += line }

    return byTime.entries
        .sortedBy { it.key }
        .map { (time, list) ->
            val original = list.first().text
            val inline = list.drop(1)
                .map { it.text }
                .filter { it.isNotBlank() && it != original }
                .distinct()
                .joinToString(" ")
            val text = trans[time]?.takeIf { it.isNotBlank() } ?: inline
            LyricLine(time, original, text, roman[time].orEmpty())
        }
        .filter { it.text.isNotBlank() || it.translation.isNotBlank() }
}

fun currentLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty()) return -1
    var index = -1

    for (i in lines.indices) {
        if (lines[i].timeMs <= positionMs + 120L) index = i else break
    }
    return if (index < 0) 0 else index
}

private fun Long.pow(n: Int): Long {
    var result = 1L
    repeat(n.coerceAtLeast(0)) { result *= 10L }
    return result
}
