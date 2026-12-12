package com.conversor.clases

internal object RecognitionText {
    private const val UNCERTAIN = "[incierto]"
    private val markers = Regex("<(?:unk|unknown|blank|blk|pad|eps|/?s)>|\\[(?:unk|unknown)\\]|[\\uFFFD\\u0000]", RegexOption.IGNORE_CASE)

    data class Result(val text: String, val uncertaintyCount: Int, val hasRecognizedContent: Boolean)

    fun hasRecognizedContent(renderedText: String): Boolean =
        renderedText.replace(UNCERTAIN, "").any { it.isLetterOrDigit() }

    fun render(raw: String): Result {
        val hits = markers.findAll(raw).toList()
        if (hits.isEmpty()) return Result(raw, 0, raw.any { it.isLetterOrDigit() })
        val text = buildString {
            var end = 0
            for (hit in hits) {
                append(raw, end, hit.range.first)
                if (lastOrNull()?.isLetterOrDigit() == true) append(' ')
                append(UNCERTAIN)
                end = hit.range.last + 1
                if (raw.getOrNull(end)?.isLetterOrDigit() == true) append(' ')
            }
            append(raw, end, raw.length)
        }
        return Result(text, hits.size, markers.replace(raw, "").any { it.isLetterOrDigit() })
    }
}
