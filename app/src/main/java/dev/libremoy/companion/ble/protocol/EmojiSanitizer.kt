package dev.libremoy.companion.ble.protocol

import java.nio.charset.StandardCharsets

/**
 * Sanitizes emojis and non-BMP characters into readable ASCII tags or strips them cleanly
 * so MoYoung watch fonts never render broken tofu boxes, then truncates safely by UTF-8 byte length.
 */
object EmojiSanitizer {
    private val commonEmojiMap = mapOf(
        "\uD83D\uDE00" to ":)", "\uD83D\uDE03" to ":)", "\uD83D\uDE04" to ":)",
        "\uD83D\uDE0A" to ":)", "\uD83D\uDE42" to ":)", "\uD83D\uDE02" to "XD",
        "\uD83E\uDD23" to "XD", "\uD83D\uDE09" to ";)", "\uD83D\uDE0D" to "<3",
        "\u2764\uFE0F" to "<3", "\u2764" to "<3", "\uD83D\uDC99" to "<3",
        "\uD83D\uDC4D" to "+1", "\uD83D\uDC4E" to "-1", "\uD83D\uDE22" to ":(",
        "\uD83D\uDE2D" to ":(", "\uD83D\uDE21" to ">:(", "\uD83D\uDD25" to "*",
        "\u2705" to "[OK]", "\u274C" to "[X]", "\u26A0\uFE0F" to "[!]",
        "\uD83D\uDCCD" to "@", "\uD83D\uDCDE" to "[Call]", "\uD83D\uDCF7" to "[Photo]"
    )

    fun sanitize(input: String): String {
        var text = input
        for ((emoji, replacement) in commonEmojiMap) {
            if (text.contains(emoji)) {
                text = text.replace(emoji, replacement)
            }
        }
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val charCount = Character.charCount(cp)
            // Keep basic ASCII + Latin + common punctuation + CJK/Cyrillic BMP; strip supplementary emojis/variation selectors
            if (cp <= 0xFFFF && cp != 0xFE0F && cp != 0xFE0E && cp != 0x200D) {
                sb.appendCodePoint(cp)
            }
            i += charCount
        }
        return sb.toString().replace(Regex("\\s+"), " ").trim()
    }

    fun truncateUtf8(input: String, maxBytes: Int, addEllipsis: Boolean = true): String {
        if (input.toByteArray(StandardCharsets.UTF_8).size <= maxBytes) return input
        val ellipsis = if (addEllipsis) "\u2026" else ""
        val ellipsisBytes = ellipsis.toByteArray(StandardCharsets.UTF_8).size
        val target = (maxBytes - ellipsisBytes).coerceAtLeast(0)
        var s = input
        while (s.isNotEmpty() && s.toByteArray(StandardCharsets.UTF_8).size > target) {
            // Avoid splitting surrogate pairs
            val lastIdx = s.length - 1
            s = if (lastIdx > 0 && Character.isLowSurrogate(s[lastIdx])) {
                s.substring(0, lastIdx - 1)
            } else {
                s.substring(0, lastIdx)
            }
        }
        return s + ellipsis
    }
}
