package app.wakeword.wake

/**
 * Splits a typed phrase into the pieces the keyword model knows, the way SentencePiece's unigram
 * model does: of all the ways to spell it with known pieces, take the best-scoring one.
 */
class PhraseTokenizer(vocabulary: String) {
    private val scores: Map<String, Float> = vocabulary.lineSequence().filter { '\t' in it }.associate {
        val (piece, score) = it.split('\t')
        piece to score.toFloat()
    }
    private val longest = scores.keys.maxOf { it.length }

    /** Null when the phrase cannot be used: see [problem]. */
    fun encode(phrase: String): List<String>? {
        if (problem(phrase) != null) return null
        // The model was trained on upper-case English; each word starts with this mark.
        val text = phrase.trim().uppercase().split(Regex("\\s+")).joinToString("") { "▁$it" }
        val best = FloatArray(text.length + 1) { Float.NEGATIVE_INFINITY }
        val from = IntArray(text.length + 1)
        best[0] = 0f
        for (end in 1..text.length) {
            for (start in maxOf(0, end - longest) until end) {
                val score = scores[text.substring(start, end)] ?: continue
                if (best[start] + score > best[end]) {
                    best[end] = best[start] + score
                    from[end] = start
                }
            }
        }
        if (best[text.length] == Float.NEGATIVE_INFINITY) return null
        val pieces = ArrayDeque<String>()
        var end = text.length
        while (end > 0) {
            pieces.addFirst(text.substring(from[end], end))
            end = from[end]
        }
        return pieces.toList()
    }

    companion object {
        /** Why [phrase] cannot be a wake phrase, or null if it can. */
        fun problem(phrase: String): String? {
            val words = phrase.trim().split(Regex("\\s+"))
            return when {
                !phrase.all { it in 'a'..'z' || it in 'A'..'Z' || it == ' ' || it == '\'' } ->
                    "Use English letters only"
                words.size < 2 -> "Use at least two words, such as \"Hey Claude\""
                else -> null
            }
        }
    }
}
