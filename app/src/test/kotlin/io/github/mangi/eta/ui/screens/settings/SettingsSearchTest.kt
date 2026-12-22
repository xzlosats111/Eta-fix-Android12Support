package io.github.mangi.eta.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    private val sampleEntries = listOf(
        SettingsSearchEntry(
            key = "llm_providers",
            group = "模型与推理",
            title = "模型供应商",
            summary = "Anthropic · claude-opus",
            keywords = listOf("provider", "api", "max_tokens", "请求体"),
        ),
        SettingsSearchEntry(
            key = "sub_custom_body",
            group = "模型与推理",
            title = "自定义请求体",
            summary = "模型与推理 · 模型供应商",
            keywords = listOf("customBody", "max_tokens", "json", "请求体"),
            isSubItem = true,
        ),
        SettingsSearchEntry(
            key = "general_language",
            group = "通用",
            title = "语言",
            keywords = listOf("language", "locale", "english", "chinese"),
        ),
        SettingsSearchEntry(
            key = "general_speech",
            group = "通用",
            title = "语音",
            keywords = listOf("tts", "asr", "voice"),
        ),
        SettingsSearchEntry(
            key = "sub_speech_synthesis",
            group = "通用",
            title = "语音合成",
            summary = "通用 · 语音",
            keywords = listOf("tts", "speak", "朗读"),
            isSubItem = true,
        ),
        SettingsSearchEntry(
            key = "sub_backup_export",
            group = "通用",
            title = "导出备份",
            summary = "通用 · 数据备份",
            keywords = listOf("export", "backup", "json"),
            isSubItem = true,
        ),
    )

    @Test
    fun blankQueryReturnsEmptyList() {
        assertTrue(SettingsSearchMatcher.filter(sampleEntries, "").isEmpty())
        assertTrue(SettingsSearchMatcher.filter(sampleEntries, "   \t  ").isEmpty())
    }

    @Test
    fun exactAndPrefixTitleMatchesRankFirst() {
        val matches = SettingsSearchMatcher.filter(sampleEntries, "语音")
        assertEquals(listOf("general_speech", "sub_speech_synthesis"), matches.map { it.key })
    }

    @Test
    fun keywordMatchIsCaseInsensitiveAndPrefersTopLevelOnTie() {
        val matches = SettingsSearchMatcher.filter(sampleEntries, "MAX_TOKENS")
        assertEquals(listOf("llm_providers", "sub_custom_body"), matches.map { it.key })
    }

    @Test
    fun multiTokenQueryUsesAndSemanticsAcrossFields() {
        val matches = SettingsSearchMatcher.filter(sampleEntries, "通用 tts")
        assertEquals(listOf("general_speech", "sub_speech_synthesis"), matches.map { it.key })

        val narrowed = SettingsSearchMatcher.filter(sampleEntries, "备份 json")
        assertEquals(listOf("sub_backup_export"), narrowed.map { it.key })
    }

    @Test
    fun unmatchedQueryReturnsEmptyList() {
        assertTrue(SettingsSearchMatcher.filter(sampleEntries, "nonexistent_setting").isEmpty())
    }

    @Test
    fun formatBreadcrumbSkipsBlankParts() {
        assertEquals(
            "通用 · 数据备份",
            formatSettingsBreadcrumb(group = "通用", pageTitle = "数据备份"),
        )
        assertEquals(
            "通用 · 数据备份 — JSON 文件",
            formatSettingsBreadcrumb(group = "通用", pageTitle = "数据备份", summary = "JSON 文件"),
        )
    }
}
