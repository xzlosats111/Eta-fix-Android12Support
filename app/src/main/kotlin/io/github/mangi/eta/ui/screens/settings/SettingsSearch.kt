package io.github.mangi.eta.ui.screens.settings

internal data class SettingsSearchEntry(
    val key: String,
    val group: String,
    val title: String,
    val summary: String = "",
    val keywords: List<String> = emptyList(),
    val isSubItem: Boolean = false,
)

internal object SettingsSearchMatcher {
    private val whitespaceRegex = Regex("\\s+")

    fun filter(
        entries: List<SettingsSearchEntry>,
        rawQuery: String,
    ): List<SettingsSearchEntry> {
        val normalizedQuery = rawQuery.trim().lowercase()
        if (normalizedQuery.isEmpty()) return emptyList()
        val tokens = normalizedQuery.split(whitespaceRegex).filter(String::isNotEmpty)
        if (tokens.isEmpty()) return emptyList()

        return entries
            .mapIndexedNotNull { index, entry ->
                val score = scoreEntry(entry, normalizedQuery, tokens) ?: return@mapIndexedNotNull null
                RankedEntry(entry = entry, score = score, originalIndex = index)
            }
            .sortedWith(
                compareBy<RankedEntry> { it.score }
                    .thenBy { it.entry.isSubItem }
                    .thenBy { it.originalIndex },
            )
            .map { it.entry }
    }

    private fun scoreEntry(
        entry: SettingsSearchEntry,
        normalizedQuery: String,
        tokens: List<String>,
    ): Int? {
        val titleLower = entry.title.lowercase()
        val summaryLower = entry.summary.lowercase()
        val groupLower = entry.group.lowercase()
        val keywordsLower = entry.keywords.map(String::lowercase)

        val allTokensMatch = tokens.all { token ->
            titleLower.contains(token) ||
                summaryLower.contains(token) ||
                groupLower.contains(token) ||
                keywordsLower.any { it.contains(token) }
        }
        if (!allTokensMatch) return null

        return when {
            titleLower == normalizedQuery -> 0
            titleLower.startsWith(normalizedQuery) -> 1
            titleLower.contains(normalizedQuery) -> 2
            tokens.all { titleLower.contains(it) } -> 3
            tokens.all { token ->
                titleLower.contains(token) || keywordsLower.any { it.contains(token) }
            } -> 4
            else -> 5
        }
    }

    private data class RankedEntry(
        val entry: SettingsSearchEntry,
        val score: Int,
        val originalIndex: Int,
    )
}

internal fun formatSettingsBreadcrumb(
    group: String,
    pageTitle: String,
    summary: String = "",
): String {
    val location = listOf(group, pageTitle)
        .map(String::trim)
        .filter(String::isNotEmpty)
        .joinToString(" · ")
    val cleanSummary = summary.trim()
    return when {
        location.isEmpty() -> cleanSummary
        cleanSummary.isEmpty() -> location
        else -> "$location — $cleanSummary"
    }
}
