package com.paradoxplaza.prisonarchitect.patools

/** Repairs repeated Sprite blocks before the native materials parser reads them. */
internal object MaterialDefinitionRepair {
    private val fieldSeparator = Regex("\\s+")

    /** Returns null if no repair is needed or if the blocks cannot be merged unambiguously. */
    @JvmStatic
    fun repairNestedSprites(source: ByteArray): ByteArray? {
        // Round-trip arbitrary file bytes, including non-UTF-8 mod names.
        val text = source.toString(Charsets.ISO_8859_1)
        val newline = if ("\r\n" in text) "\r\n" else "\n"
        var output: StringBuilder? = null
        var copied = 0
        var cursor = 0
        while (cursor < text.length) {
            while (cursor < text.length && isTokenSpace(text[cursor])) cursor++
            if (cursor == text.length) break

            val headerEnd = lineEnd(text, cursor)
            val kind = blockKind(text.substring(cursor, headerEnd))
            cursor = headerEnd
            if (kind != "Sprite" && kind != "ToolbarSprite") continue

            val firstEnd = bodyEnd(text, headerEnd)
            cursor = firstEnd
            val fields = spriteFields(text, headerEnd, firstEnd) ?: continue
            val extras = StringBuilder()
            while (cursor < text.length) {
                val nextHeaderEnd = lineEnd(text, cursor)
                if (blockKind(text.substring(cursor, nextHeaderEnd)) != kind) break

                cursor = bodyEnd(text, nextHeaderEnd)
                val duplicate = spriteFields(text, nextHeaderEnd, cursor) ?: return null
                for ((key, line) in duplicate) {
                    val previous = fields.putIfAbsent(key, line)
                    if (previous == null) extras.append(line)
                    else if (previous != line) return null
                }
            }
            if (cursor == firstEnd) continue

            // The existing END after a malformed run belongs to the enclosing object.
            if (output == null) output = StringBuilder(text.length)
            output.append(text, copied, firstEnd).append(extras).append("END").append(newline)
            copied = cursor
        }
        val contents = output?.append(text, copied, text.length)?.toString() ?: return null
        return if (balanced(contents)) contents.toByteArray(Charsets.ISO_8859_1) else null
    }

    private fun lineEnd(text: String, start: Int): Int {
        val newline = text.indexOf('\n', start)
        return if (newline < 0) text.length else newline + 1
    }

    private fun bodyEnd(text: String, start: Int): Int {
        var cursor = start
        while (cursor < text.length) {
            val end = lineEnd(text, cursor)
            val line = text.substring(cursor, end).trim { it <= ' ' }
            if (line == "END" || line.startsWith("BEGIN ") || line.startsWith("BEGIN\t")) break
            cursor = end
        }
        return cursor
    }

    private fun blockKind(line: String): String? {
        val trimmed = line.trim { it <= ' ' }
        if (!trimmed.startsWith("BEGIN")) return null
        val tokens = fieldSeparator.split(trimmed, limit = 3)
        return if (tokens.size == 2 && tokens[0] == "BEGIN") tokens[1] else null
    }

    /** Keep original lines, including indentation and terminators, for comparison and insertion. */
    private fun spriteFields(text: String, start: Int, end: Int): MutableMap<String, String>? {
        val fields = linkedMapOf<String, String>()
        var cursor = start
        while (cursor < end) {
            val next = lineEnd(text, cursor)
            val line = text.substring(cursor, next)
            cursor = next
            val trimmed = line.trim { it <= ' ' }
            if (trimmed.isEmpty()) continue
            val tokens = fieldSeparator.split(trimmed, limit = 3)
            if (tokens.size < 2 || fields.putIfAbsent(tokens[0], line) != null) return null
        }
        return fields
    }

    private fun balanced(text: String): Boolean {
        var depth = 0
        var cursor = 0
        while (cursor < text.length) {
            if (isTokenSpace(text[cursor])) {
                cursor++
                continue
            }
            val start = cursor++
            while (cursor < text.length && !isTokenSpace(text[cursor])) cursor++
            when (cursor - start) {
                5 -> if (text.regionMatches(start, "BEGIN", 0, 5)) depth++
                3 -> if (text.regionMatches(start, "END", 0, 3)) {
                    if (--depth < 0) return false
                }
            }
        }
        return depth == 0
    }

    private fun isTokenSpace(value: Char) = value == ' ' || value in '\t'..'\r'
}
