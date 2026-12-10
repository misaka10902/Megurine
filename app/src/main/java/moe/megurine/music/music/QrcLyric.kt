package moe.megurine.music.music








internal object QrcLyric {

    class Word(val begin: Long, val duration: Long, val text: String)

    class Line(
        val begin: Long,
        val duration: Long,
        val text: String,
        val words: List<Word>,
    )

    
    private val LINE_TAG = Regex("""\[(\d+),(\d+)]""")

    
    private val WORD_TAG = Regex("""\((\d+),(\d+)\)""")

    
    private val LRC_STAMP = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

    fun parse(raw: String): List<Line> {
        if (raw.isBlank()) return emptyList()
        val headers = LINE_TAG.findAll(raw).toList()
        if (headers.isEmpty()) return emptyList()

        val lines = ArrayList<Line>(headers.size)
        headers.forEachIndexed { index, header ->
            val begin = header.groupValues[1].toLongOrNull() ?: return@forEachIndexed
            val duration = header.groupValues[2].toLongOrNull() ?: 0L
            val bodyStart = header.range.last + 1
            val bodyEnd = headers.getOrNull(index + 1)?.range?.first ?: raw.length
            if (bodyStart >= bodyEnd) return@forEachIndexed
            
            val body = raw.substring(bodyStart, bodyEnd).trim('\r', '\n')
            if (body.isEmpty()) return@forEachIndexed
            lines += parseBody(begin, duration, body)
        }
        return lines.sortedBy { it.begin }
    }

    private fun parseBody(begin: Long, duration: Long, body: String): Line {
        val words = ArrayList<Word>()
        var cursor = 0
        
        
        WORD_TAG.findAll(body).forEach { match ->
            val text = body.substring(cursor, match.range.first)
            cursor = match.range.last + 1
            val start = match.groupValues[1].toLongOrNull() ?: return@forEach
            val wordDuration = match.groupValues[2].toLongOrNull() ?: 0L
            words += Word(start, wordDuration, text)
        }
        
        if (words.isNotEmpty() && cursor < body.length) {
            val tail = body.substring(cursor)
            if (tail.isNotEmpty()) {
                val last = words[words.lastIndex]
                words[words.lastIndex] = Word(last.begin, last.duration, last.text + tail)
            }
        }
        val text = if (words.isEmpty()) body.trim() else words.joinToString("") { it.text }
        return Line(begin, duration, text.trim(), words)
    }

    
    fun enhancedLrc(lines: List<Line>): String = buildString {
        lines.forEach { line ->
            if (line.text.isBlank() && line.words.isEmpty()) return@forEach
            append('[').append(stamp(line.begin)).append(']')
            if (line.words.isEmpty()) {
                append(line.text)
            } else {
                line.words.forEach { word ->
                    append('<').append(stamp(word.begin)).append('>').append(word.text)
                }
            }
            append('\n')
        }
    }

    
    fun plainLrc(lines: List<Line>): String = buildString {
        lines.forEach { line ->
            if (line.text.isBlank()) return@forEach
            append('[').append(stamp(line.begin)).append(']').append(line.text).append('\n')
        }
    }

    



    fun toLrc(raw: String): String {
        val lines = parse(raw)
        return if (lines.isNotEmpty()) plainLrc(lines) else normalizeLrc(raw)
    }

    
    fun normalizeLrc(raw: String): String {
        if (raw.isBlank()) return ""
        return raw.lineSequence()
            .mapNotNull { line -> normalizeLine(line) }
            .joinToString("\n")
    }

    private fun normalizeLine(line: String): String? {
        val text = line.trim()
        if (text.isEmpty()) return null
        val out = StringBuilder(text.length + 8)
        var cursor = 0
        while (true) {
            val tag = LRC_STAMP.matchAt(text, cursor) ?: break
            out.append('[')
            appendStamp(out, millisOf(tag))
            out.append(']')
            cursor = tag.range.last + 1
        }
        if (out.isEmpty()) return text
        return out.append(text, cursor, text.length).toString()
    }

    private fun milliOf(fractionRaw: String): Long {
        if (fractionRaw.isEmpty()) return 0L
        val value = fractionRaw.toLongOrNull() ?: 0L
        return when (fractionRaw.length) {
            1 -> value * 100L
            2 -> value * 10L
            else -> value
        }
    }

    
    fun alignTranslation(lyric: String, translation: String): String {
        val source = translation.trim()
        if (source.isEmpty()) return ""
        val times = lineTimes(lyric)
        val rows = stampRows(source)
        if (times.isEmpty() || rows.isEmpty()) return normalizeLrc(source)
        val out = StringBuilder(source.length + 64)
        if (rows.size == times.size) {
            
            rows.forEachIndexed { index, row -> appendRow(out, times[index], row.second) }
            return out.toString()
        }
        
        var cursor = 0
        rows.forEach { row ->
            if (cursor >= times.size) return@forEach
            val index = nearestFrom(times, cursor, row.first)
            appendRow(out, times[index], row.second)
            cursor = index + 1
        }
        return out.toString()
    }

    private fun appendRow(out: StringBuilder, ms: Long, text: String) {
        if (text.isEmpty()) return
        out.append('[')
        appendStamp(out, ms)
        out.append(']').append(text).append('\n')
    }

    private fun lineTimes(raw: String): LongArray {
        val times = ArrayList<Long>()
        raw.lineSequence().forEach { line ->
            val text = line.trim()
            if (text.isEmpty()) return@forEach
            val tag = LRC_STAMP.matchAt(text, 0) ?: return@forEach
            times += millisOf(tag)
        }
        return times.toLongArray()
    }

    private fun stampRows(raw: String): List<Pair<Long, String>> {
        val rows = ArrayList<Pair<Long, String>>()
        raw.lineSequence().forEach { line ->
            val text = line.trim()
            if (text.isEmpty()) return@forEach
            val tag = LRC_STAMP.matchAt(text, 0) ?: return@forEach
            val body = text.substring(tag.range.last + 1).trim()
            if (body.isNotEmpty()) rows += millisOf(tag) to body
        }
        return rows
    }

    private fun millisOf(tag: MatchResult): Long {
        val minute = tag.groupValues[1].toLongOrNull() ?: 0L
        val second = tag.groupValues[2].toLongOrNull() ?: 0L
        return minute * 60_000L + second * 1_000L + milliOf(tag.groupValues[3])
    }

    
    private fun nearestFrom(times: LongArray, from: Int, target: Long): Int {
        var low = from
        var high = times.lastIndex
        while (low < high) {
            val mid = (low + high) ushr 1
            if (times[mid] < target) low = mid + 1 else high = mid
        }
        if (low > from) {
            val before = kotlin.math.abs(target - times[low - 1])
            val after = kotlin.math.abs(times[low] - target)
            if (before <= after) return low - 1
        }
        return low
    }

    private fun stamp(ms: Long): String {
        val out = StringBuilder(10)
        appendStamp(out, ms)
        return out.toString()
    }

    private fun appendStamp(out: StringBuilder, ms: Long) {
        val value = ms.coerceAtLeast(0L)
        val minute = value / 60_000L
        val second = value % 60_000L / 1_000L
        val fraction = value % 1_000L
        if (minute < 10) out.append('0')
        out.append(minute).append(':')
        if (second < 10) out.append('0')
        out.append(second).append('.')
        if (fraction < 100) out.append('0')
        if (fraction < 10) out.append('0')
        out.append(fraction)
    }
}
