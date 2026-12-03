package com.example.voiceflow.domain.text

/** Pure logic for inserting dictated text into an existing field's content (unit-tested). */
object TextMerge {

    data class Result(val text: String, val cursor: Int)

    private const val NO_SPACE_BEFORE = ".,!?;:)]}…»”'"

    /**
     * The user's real text in a field, or "" when the field only shows its placeholder.
     * Some apps (Telegram's "Сообщение"/"Message") draw their own hint and report it as the node
     * text without setting isShowingHintText, so also compare against the hint and content description.
     * Well-known placeholders count too, unless the cursor sits inside the text ([selectionStart] > 0),
     * which an empty field cannot report: then the user really typed that word.
     */
    fun realText(
        text: CharSequence?,
        hint: CharSequence?,
        showingHint: Boolean,
        description: CharSequence? = null,
        selectionStart: Int = -1,
    ): String {
        val value = text?.toString().orEmpty()
        val normalized = Placeholders.normalize(value)
        if (showingHint || normalized.isEmpty() && value.none { it in ".…:" }) return ""
        if (!hint.isNullOrBlank() && normalized == Placeholders.normalize(hint)) return ""
        if (!description.isNullOrBlank() && normalized == Placeholders.normalize(description)) return ""
        if (selectionStart <= 0 && Placeholders.isKnown(value)) return ""
        return value
    }

    /**
     * Inserts [insertion] at the selection (replacing it if non-empty), or appends when the
     * selection is unknown (-1). Adds a separating space or newline where words would otherwise
     * collide, so dictating twice in a row reads naturally.
     */
    fun merge(existing: String, selectionStart: Int, selectionEnd: Int, insertion: String): Result {
        val start = selectionStart.takeIf { it in 0..existing.length } ?: existing.length
        val end = selectionEnd.takeIf { it in start..existing.length } ?: start
        val before = existing.substring(0, start)
        val after = existing.substring(end)

        var piece = insertion.trim()
        if (piece.isEmpty()) return Result(existing, start)

        val isList = piece.startsWith("- ") || piece.startsWith("• ")
        if (before.isNotEmpty()) {
            val last = before.last()
            piece = when {
                isList && last != '\n' -> "\n$piece"
                !last.isWhitespace() && piece.first() !in NO_SPACE_BEFORE -> " $piece"
                else -> piece
            }
        }
        if (after.isNotEmpty() && !after.first().isWhitespace() && after.first() !in NO_SPACE_BEFORE) {
            piece = if (isList) "$piece\n" else "$piece "
        }
        return Result(before + piece + after, before.length + piece.length)
    }
}
