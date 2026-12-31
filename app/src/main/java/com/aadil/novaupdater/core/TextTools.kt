package com.aadil.novaupdater.core

import java.util.Locale

/** Pure operations for the in-memory editor. No files, clipboard reads or text history on disk. */
internal object TextTools {
    const val MAX_UNITS = 20_000 // Bound UTF-16 input and case expansions before replacing the text.

    enum class Action { UPPER, LOWER, UNIQUE_LINES }

    // Letters and numbers start words. Keep combining marks, joiners and internal apostrophes
    // with the same word. This counts tokens, without a language-specific dictionary.
    private val words = Regex("""[\p{L}\p{N}][\p{L}\p{N}\p{M}\u200C\u200D'’]*""")
    private val newline = Regex("""\r\n|[\r\n]""")

    fun wordCount(text: String): Int = words.findAll(text).count()

    /** Keep the first exact nonblank line, paragraph breaks, and the original final newline policy. */
    fun uniqueLines(text: String): String = buildString {
        val seen = hashSetOf<String>()
        var start = 0
        var separator = ""
        fun keep(line: String, ending: String) {
            if (line.isBlank() || seen.add(line)) {
                append(separator)
                append(line)
                separator = ending
            }
        }
        for (match in newline.findAll(text)) {
            keep(text.substring(start, match.range.first), match.value)
            start = match.range.last + 1
        }
        if (start == text.length) append(separator) else keep(text.substring(start), "")
    }

    class Editor private constructor(
        val text: String,
        private val previous: String?,
        val tooLong: Boolean,
    ) {
        constructor() : this("", null, false)

        val canUndo get() = previous != null

        fun edit(value: String): Editor = when {
            value.length > MAX_UNITS -> Editor(text, previous, true)
            value == text && !tooLong -> this
            else -> Editor(value, null, false)
        }

        fun transform(action: Action): Editor {
            val next = when (action) {
                Action.UPPER -> text.uppercase(Locale.ROOT)
                Action.LOWER -> text.lowercase(Locale.ROOT)
                Action.UNIQUE_LINES -> uniqueLines(text)
            }
            return when {
                next.length > MAX_UNITS -> Editor(text, previous, true)
                next == text -> Editor(text, previous, false)
                else -> Editor(next, text, false)
            }
        }

        fun undo(): Editor = if (previous == null) this else Editor(previous, null, false)
    }
}
