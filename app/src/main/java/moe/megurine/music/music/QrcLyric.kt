package moe.megurine.music.music

/**
 * QRC 歌词文本解析：行头 `[开始毫秒,时长毫秒]`，逐字 `文本(开始毫秒,时长毫秒)`。
 *
 * 时间全部是相对歌曲开头的绝对毫秒，不需要再做累加。解析结果统一转成增强 LRC
 * （`[mm:ss.xxx]` 行时间 + `<mm:ss.xxx>` 逐字时间），直接交给 [buildLyrics] 处理，
 * 渲染层不用为它新增格式判断。
 */
internal object QrcLyric {

    class Word(val begin: Long, val duration: Long, val text: String)

    class Line(
        val begin: Long,
        val duration: Long,
        val text: String,
        val words: List<Word>,
    )

    /** 行时间标签：开始时间与持续时间（毫秒）。 */
    private val LINE_TAG = Regex("""\[(\d+),(\d+)]""")

    /** 逐字标签：紧跟在文本之后的 `(开始毫秒,时长毫秒)`。 */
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
            // 行正文会带上行尾的换行，先裁掉，避免逐字时间轴里混进空行。
            val body = raw.substring(bodyStart, bodyEnd).trim('\r', '\n')
            if (body.isEmpty()) return@forEachIndexed
            lines += parseBody(begin, duration, body)
        }
        return lines.sortedBy { it.begin }
    }

    private fun parseBody(begin: Long, duration: Long, body: String): Line {
        val words = ArrayList<Word>()
        var cursor = 0
        // 逐字文本可能自带括号（如「(Jay Chou)」），所以取「上一个标签之后到本标签之前」
        // 的整段作为字面，不能靠 `[^()]` 排除括号，否则括号会被吞掉。
        WORD_TAG.findAll(body).forEach { match ->
            val text = body.substring(cursor, match.range.first)
            cursor = match.range.last + 1
            val start = match.groupValues[1].toLongOrNull() ?: return@forEach
            val wordDuration = match.groupValues[2].toLongOrNull() ?: 0L
            words += Word(start, wordDuration, text)
        }
        // 行尾没跟时间标签的残留文字并到最后一个字上，避免丢字。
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

    /** 逐字增强 LRC：`[00:27.820]<00:27.820>故<00:28.120>事…` */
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

    /** 普通 LRC：只保留行时间与整行文本。 */
    fun plainLrc(lines: List<Line>): String = buildString {
        lines.forEach { line ->
            if (line.text.isBlank()) return@forEach
            append('[').append(stamp(line.begin)).append(']').append(line.text).append('\n')
        }
    }

    /**
     * 某个歌词块统一成普通 LRC：QRC 转成行级时间，本身就是 LRC 的原样返回
     * （QQ 的译文块 contentts 是明文 LRC，并不是密文）。
     */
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
