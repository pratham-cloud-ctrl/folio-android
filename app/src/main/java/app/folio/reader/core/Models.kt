package app.folio.reader.core

data class Document(
    val id: String, val name: String, val bytes: Long, val pages: Int,
    val added: Long, val opened: Long = 0, val page: Int = 0,
    val starred: Boolean = false, val collection: String = "", val locked: Boolean = false
)

data class ReadingSettings(val theme: String = "system", val paper: String = "original", val keepAwake: Boolean = true, val horizontal: Boolean = false)
data class SearchHit(val page: Int, val excerpt: String)
data class OutlineEntry(val title: String, val page: Int)
data class FormEntry(val name: String, val label: String, val value: String, val kind: String, val options: List<String> = emptyList())

object PageSelection {
    /** One based user input. Order is preserved; duplicates rejected to avoid accidental duplication. */
    fun parse(text: String, count: Int): List<Int> {
        require(count > 0) { "This document has no pages." }
        require(text.isNotBlank()) { "Enter pages, for example 1–3, 5." }
        val result = mutableListOf<Int>()
        val seen=HashSet<Int>()
        text.replace('–', '-').replace('—', '-').split(',').forEach { segment ->
            val part = segment.trim()
            require(part.isNotEmpty()) { "Remove the empty page entry." }
            val ends = part.split('-').map { it.trim().toIntOrNull() ?: error("Use page numbers and ranges, for example 1-3, 5.") }
            require(ends.size in 1..2) { "Use a start and end for each range." }
            val start = ends.first(); val end = ends.last()
            require(start in 1..count && end in 1..count) { "Pages must be between 1 and $count." }
            require(kotlin.math.abs(end.toLong()-start)+1+result.size<=10_000) { "Choose at most 10,000 pages at a time." }
            val range = if (start <= end) start..end else start downTo end
            range.forEach { require(seen.add(it-1)) { "Page $it appears more than once." }; result += it - 1 }
        }
        return result
    }
}

fun displaySize(bytes: Long): String = when {
    bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
    else -> "${(bytes / 1024).coerceAtLeast(1)} KB"
}
