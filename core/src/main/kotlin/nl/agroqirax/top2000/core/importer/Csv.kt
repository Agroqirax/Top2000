package nl.agroqirax.top2000.core.importer

/**
 * RFC 4180 CSV reader that copes with what playlist exporters actually produce: a UTF-8 BOM,
 * `,` `;` or tab as separator (Excel in Dutch locales writes `;`), quoted fields with embedded
 * separators, quotes ("") and line breaks, CRLF or LF line ends, and blank lines.
 */
object Csv {
    private val CANDIDATES = charArrayOf(',', ';', '\t')

    fun parse(text: String, delimiter: Char = detectDelimiter(text)): List<List<String>> {
        val src = text.removePrefix("\uFEFF")
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        fun endField() {
            row.add(field.toString())
            field.setLength(0)
        }
        fun endRow() {
            endField()
            if (row.any { it.isNotBlank() }) rows.add(row)
            row = ArrayList()
        }
        while (i < src.length) {
            val c = src[i]
            when {
                inQuotes && c == '"' && src.getOrNull(i + 1) == '"' -> {
                    field.append('"'); i++
                }
                c == '"' && (inQuotes || field.isBlank()) -> {
                    if (!inQuotes) field.setLength(0) // ignore spaces before an opening quote
                    inQuotes = !inQuotes
                }
                inQuotes -> field.append(c)
                c == delimiter -> endField()
                c == '\r' -> {
                    if (src.getOrNull(i + 1) == '\n') i++
                    endRow()
                }
                c == '\n' -> endRow()
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    /** The candidate separator that occurs most often outside quotes on the first line. */
    fun detectDelimiter(text: String): Char {
        val counts = IntArray(CANDIDATES.size)
        var inQuotes = false
        for (c in text.removePrefix("\uFEFF")) {
            if (c == '"') inQuotes = !inQuotes
            if (!inQuotes && (c == '\n' || c == '\r')) break
            if (!inQuotes) CANDIDATES.indexOf(c).takeIf { it >= 0 }?.let { counts[it]++ }
        }
        val best = counts.indices.maxBy { counts[it] }
        return if (counts[best] == 0) ',' else CANDIDATES[best]
    }
}
