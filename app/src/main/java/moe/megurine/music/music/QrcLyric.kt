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
        return if (lines.isNotEmpty()) plainLrc(lines) else raw.trim()
    }

    private fun stamp(ms: Long): String {
        val value = ms.coerceAtLeast(0L)
        val minute = value / 60_000L
        val second = value % 60_000L / 1_000L
        val fraction = value % 1_000L
        return buildString {
            if (minute < 10) append('0')
            append(minute).append(':')
            if (second < 10) append('0')
            append(second).append('.')
            if (fraction < 100) append('0')
            if (fraction < 10) append('0')
            append(fraction)
        }
    }
}
