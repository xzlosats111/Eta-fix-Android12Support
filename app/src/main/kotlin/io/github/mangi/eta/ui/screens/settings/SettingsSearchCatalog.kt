package io.github.mangi.eta.ui.screens.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountTree
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.JoinLeft
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import io.github.mangi.eta.R
import io.github.mangi.eta.ui.navigation.AppRoute

internal data class SettingsSubPageSearchItem(
    val entry: SettingsSearchEntry,
    val icon: ImageVector,
    val route: AppRoute,
)

@Composable
internal fun rememberSettingsSubPageSearchItems(): List<SettingsSubPageSearchItem> {
    val groupLlm = stringResource(R.string.settings_llm_providers)
    val pageProviders = stringResource(R.string.ui_model_provider_e8c7f5)

    val groupConversation = stringResource(R.string.settings_conversation_memory)
    val pageTitleSettings = stringResource(R.string.conversation_title_settings_title)

    val groupExtensions = stringResource(R.string.settings_extensions)
    val pageSubagents = stringResource(R.string.ui_misc_route_subagents)

    val groupTools = stringResource(R.string.ui_tool_a72ef1)
    val pageWebTools = stringResource(R.string.web_tools_settings_title)
    val pageImageGen = stringResource(R.string.image_gen_settings_title)
    val pageLinux = stringResource(R.string.ui_linux_tool_environment_314d22)

    val groupGeneral = stringResource(R.string.settings_general)
    val pageAppearance = stringResource(R.string.appearance_title)
    val pageSpeech = stringResource(R.string.speech_settings_title)
    val pageBackup = stringResource(R.string.data_backup_title)

    val groupAssistant = stringResource(R.string.ui_system_assistant_takes_over_f46043)
    val pageAssistantOverlay = stringResource(R.string.assistant_overlay_settings_title)

    val groupPermissions = stringResource(R.string.settings_permissions_enhancements)
    val pageSystemEnhance = stringResource(R.string.capability_enhancements)

    fun subItem(
        key: String,
        group: String,
        pageTitle: String,
        title: String,
        icon: ImageVector,
        route: AppRoute,
        keywords: List<String> = emptyList(),
        summary: String = "",
    ) = SettingsSubPageSearchItem(
        entry = SettingsSearchEntry(
            key = key,
            group = group,
            title = title,
            summary = formatSettingsBreadcrumb(group = group, pageTitle = pageTitle, summary = summary),
            keywords = keywords + listOf(pageTitle, group),
            isSubItem = true,
        ),
        icon = icon,
        route = route,
    )

    return listOf(
        // Model providers & models
        subItem(
            key = "sub_provider_custom_body",
            group = groupLlm,
            pageTitle = pageProviders,
            title = stringResource(R.string.provider_custom_body_title),
            icon = Icons.Rounded.Tune,
            route = AppRoute.ModelProviders,
            keywords = listOf("custom body", "customBody", "json", "max_tokens", "max_output_tokens", "temperature", "top_p", "请求体", "自定义请求体", "参数", "覆盖", "继承"),
        ),
        subItem(
            key = "sub_provider_custom_headers",
            group = groupLlm,
            pageTitle = pageProviders,
            title = stringResource(R.string.provider_i18n_custom_headers),
            icon = Icons.Rounded.Cloud,
            route = AppRoute.ModelProviders,
            keywords = listOf("header", "headers", "http", "user-agent", "anthropic-version", "authorization", "请求头", "自定义请求头"),
        ),
        subItem(
            key = "sub_provider_models",
            group = groupLlm,
            pageTitle = pageProviders,
            title = stringResource(R.string.ui_model_management_183414),
            icon = Icons.Rounded.Cloud,
            route = AppRoute.ModelProviders,
            keywords = listOf("api key", "base url", "endpoint", "oauth", "model", "models", "claude", "openai", "gemini", "codex", "grok", "模型", "密钥", "接口地址", "登录", "供应商"),
        ),
        subItem(
            key = "sub_provider_context_length",
            group = groupLlm,
            pageTitle = pageProviders,
            title = stringResource(R.string.ui_context_length_tokens_227860),
            icon = Icons.Rounded.Tune,
            route = AppRoute.ModelProviders,
            keywords = listOf("context", "window", "token", "tokens", "上下文", "长度", "窗口"),
        ),
        // Conversation title
        subItem(
            key = "sub_title_enabled",
            group = groupConversation,
            pageTitle = pageTitleSettings,
            title = stringResource(R.string.conversation_title_settings_enabled),
            icon = Icons.Rounded.AutoAwesome,
            route = AppRoute.ConversationTitleSettings,
            keywords = listOf("title", "auto", "标题", "自动标题", "会话标题"),
        ),
        subItem(
            key = "sub_title_model",
            group = groupConversation,
            pageTitle = pageTitleSettings,
            title = stringResource(R.string.conversation_title_settings_model),
            icon = Icons.Rounded.AutoAwesome,
            route = AppRoute.ConversationTitleSettings,
            keywords = listOf("title model", "标题模型", "总结模型"),
        ),
        subItem(
            key = "sub_title_reasoning",
            group = groupConversation,
            pageTitle = pageTitleSettings,
            title = stringResource(R.string.conversation_title_settings_reasoning_effort),
            icon = Icons.Rounded.Tune,
            route = AppRoute.ConversationTitleSettings,
            keywords = listOf("reasoning", "effort", "thinking", "标题思考", "思考强度"),
        ),
        // Subagents
        subItem(
            key = "sub_subagent_enable",
            group = groupExtensions,
            pageTitle = pageSubagents,
            title = stringResource(R.string.subagent_settings_enable),
            icon = Icons.Rounded.JoinLeft,
            route = AppRoute.Subagents,
            keywords = listOf("subagent", "agent", "子代理", "多代理"),
        ),
        subItem(
            key = "sub_subagent_model",
            group = groupExtensions,
            pageTitle = pageSubagents,
            title = stringResource(R.string.subagent_settings_model),
            icon = Icons.Rounded.JoinLeft,
            route = AppRoute.Subagents,
            keywords = listOf("subagent model", "子代理模型"),
        ),
        subItem(
            key = "sub_subagent_reasoning",
            group = groupExtensions,
            pageTitle = pageSubagents,
            title = stringResource(R.string.subagent_settings_reasoning),
            icon = Icons.Rounded.Tune,
            route = AppRoute.Subagents,
            keywords = listOf("subagent reasoning", "effort", "thinking", "子代理思考", "思考强度"),
        ),
        // Tools & Web & ImageGen & Linux
        subItem(
            key = "sub_web_search_service",
            group = groupTools,
            pageTitle = pageWebTools,
            title = stringResource(R.string.web_tools_search_service),
            icon = Icons.Rounded.TravelExplore,
            route = AppRoute.WebToolsSettings,
            keywords = listOf("search", "web", "deepseek", "tavily", "brave", "serper", "联网", "搜索", "搜索引擎"),
        ),
        subItem(
            key = "sub_web_fetch_service",
            group = groupTools,
            pageTitle = pageWebTools,
            title = stringResource(R.string.web_tools_fetch_service),
            icon = Icons.Rounded.TravelExplore,
            route = AppRoute.WebToolsSettings,
            keywords = listOf("fetch", "scrape", "reader", "jina", "网页抓取", "抓网页", "联网"),
        ),
        subItem(
            key = "sub_imagegen_enable",
            group = groupTools,
            pageTitle = pageImageGen,
            title = stringResource(R.string.imagegen_enable_title),
            icon = Icons.Rounded.Image,
            route = AppRoute.ImageGenSettings,
            keywords = listOf("image", "draw", "gen", "doubao", "qwen", "siliconflow", "xai", "生图", "画图", "图片生成", "水印"),
        ),
        subItem(
            key = "sub_imagegen_aspect_ratio",
            group = groupTools,
            pageTitle = pageImageGen,
            title = stringResource(R.string.imagegen_default_aspect_ratio),
            icon = Icons.Rounded.Image,
            route = AppRoute.ImageGenSettings,
            keywords = listOf("ratio", "aspect", "size", "比例", "画幅", "生图"),
        ),
        subItem(
            key = "sub_imagegen_gallery",
            group = groupTools,
            pageTitle = pageImageGen,
            title = stringResource(R.string.imagegen_open_gallery),
            icon = Icons.Rounded.Image,
            route = AppRoute.ImageGenSettings,
            keywords = listOf("gallery", "local", "images", "图库", "本地图片"),
        ),
        subItem(
            key = "sub_linux_workspace",
            group = groupTools,
            pageTitle = pageLinux,
            title = stringResource(R.string.capability_workspace),
            icon = Icons.Rounded.Inventory2,
            route = AppRoute.LinuxEnvironment,
            keywords = listOf("workspace", "terminal", "shell", "bash", "linux", "工作区", "终端"),
        ),
        subItem(
            key = "sub_linux_shared_folders",
            group = groupTools,
            pageTitle = pageLinux,
            title = stringResource(R.string.shared_folders_entry_title),
            icon = Icons.Rounded.Inventory2,
            route = AppRoute.LinuxEnvironment,
            keywords = listOf("shared", "folder", "storage", "共享文件夹", "挂载", "目录"),
        ),
        subItem(
            key = "sub_linux_files",
            group = groupTools,
            pageTitle = pageLinux,
            title = stringResource(R.string.linux_files_entry_title),
            icon = Icons.Rounded.Inventory2,
            route = AppRoute.LinuxEnvironment,
            keywords = listOf("linux files", "rootfs", "文件", "环境文件"),
        ),
        subItem(
            key = "sub_linux_apk_analysis",
            group = groupTools,
            pageTitle = pageLinux,
            title = stringResource(R.string.ui_apk_analysis_95ad17),
            icon = Icons.Rounded.Dashboard,
            route = AppRoute.LinuxEnvironment,
            keywords = listOf("apk", "jadx", "decompile", "反编译", "分析"),
        ),
        // Appearance
        subItem(
            key = "sub_appearance_theme",
            group = groupGeneral,
            pageTitle = pageAppearance,
            title = stringResource(R.string.appearance_theme_mode),
            icon = Icons.Rounded.Palette,
            route = AppRoute.AppearanceSettings,
            keywords = listOf("theme", "dark", "light", "system", "主题", "深色", "浅色", "暗色", "夜间"),
        ),
        subItem(
            key = "sub_appearance_monet",
            group = groupGeneral,
            pageTitle = pageAppearance,
            title = stringResource(R.string.appearance_monet),
            icon = Icons.Rounded.Palette,
            route = AppRoute.AppearanceSettings,
            keywords = listOf("monet", "dynamic color", "wallpaper", "莫奈", "取色", "壁纸取色"),
        ),
        subItem(
            key = "sub_appearance_palette",
            group = groupGeneral,
            pageTitle = pageAppearance,
            title = stringResource(R.string.appearance_palette_style),
            icon = Icons.Rounded.Palette,
            route = AppRoute.AppearanceSettings,
            keywords = listOf("palette", "style", "配色", "风格", "色调"),
        ),
        subItem(
            key = "sub_appearance_accent",
            group = groupGeneral,
            pageTitle = pageAppearance,
            title = stringResource(R.string.appearance_accent_color),
            icon = Icons.Rounded.Palette,
            route = AppRoute.AppearanceSettings,
            keywords = listOf("accent", "color", "强调色", "主题色"),
        ),
        subItem(
            key = "sub_appearance_pure_black",
            group = groupGeneral,
            pageTitle = pageAppearance,
            title = stringResource(R.string.appearance_pure_black),
            icon = Icons.Rounded.Palette,
            route = AppRoute.AppearanceSettings,
            keywords = listOf("amoled", "oled", "pure black", "纯黑", "深黑"),
        ),
        subItem(
            key = "sub_appearance_swipe_dismiss",
            group = groupGeneral,
            pageTitle = pageAppearance,
            title = stringResource(R.string.appearance_swipe_dismiss),
            icon = Icons.Rounded.Palette,
            route = AppRoute.AppearanceSettings,
            keywords = listOf("swipe", "gesture", "back", "侧滑", "滑动返回", "手势"),
        ),
        subItem(
            key = "sub_appearance_predictive_back",
            group = groupGeneral,
            pageTitle = pageAppearance,
            title = stringResource(R.string.appearance_predictive_back),
            icon = Icons.Rounded.Palette,
            route = AppRoute.AppearanceSettings,
            keywords = listOf("predictive", "back", "预测性返回", "返回动画"),
        ),
        subItem(
            key = "sub_appearance_blur",
            group = groupGeneral,
            pageTitle = pageAppearance,
            title = stringResource(R.string.appearance_progressive_blur),
            icon = Icons.Rounded.Palette,
            route = AppRoute.AppearanceSettings,
            keywords = listOf("blur", "glass", "毛玻璃", "模糊", "渐进模糊"),
        ),
        // Speech
        subItem(
            key = "sub_speech_recognition",
            group = groupGeneral,
            pageTitle = pageSpeech,
            title = stringResource(R.string.speech_recognition_title),
            icon = Icons.Rounded.Mic,
            route = AppRoute.SpeechRecognition,
            keywords = listOf("asr", "stt", "voice", "mic", "dictation", "语音识别", "转文字", "麦克风"),
        ),
        subItem(
            key = "sub_speech_synthesis",
            group = groupGeneral,
            pageTitle = pageSpeech,
            title = stringResource(R.string.speech_synthesis_title),
            icon = Icons.Rounded.Mic,
            route = AppRoute.SpeechSynthesis,
            keywords = listOf("tts", "voice", "speak", "read", "语音合成", "朗读", "播报"),
        ),
        subItem(
            key = "sub_speech_auto_speak",
            group = groupGeneral,
            pageTitle = pageSpeech,
            title = stringResource(R.string.speech_auto_speak),
            icon = Icons.Rounded.Mic,
            route = AppRoute.SpeechSettings,
            keywords = listOf("auto speak", "tts", "voice", "自动播报", "自动朗读"),
        ),
        subItem(
            key = "sub_speech_oss",
            group = groupGeneral,
            pageTitle = pageSpeech,
            title = stringResource(R.string.speech_oss_title),
            icon = Icons.Rounded.Cloud,
            route = AppRoute.SpeechOss,
            keywords = listOf("oss", "bucket", "storage", "aliyun", "录音", "存储", "对象存储"),
        ),
        // Backup
        subItem(
            key = "sub_backup_export",
            group = groupGeneral,
            pageTitle = pageBackup,
            title = stringResource(R.string.data_backup_export),
            icon = Icons.Rounded.Description,
            route = AppRoute.DataBackup,
            keywords = listOf("export", "backup", "json", "save", "导出", "备份"),
        ),
        subItem(
            key = "sub_backup_import",
            group = groupGeneral,
            pageTitle = pageBackup,
            title = stringResource(R.string.data_backup_import),
            icon = Icons.Rounded.Description,
            route = AppRoute.DataBackup,
            keywords = listOf("import", "restore", "backup", "导入", "恢复", "还原", "备份"),
        ),
        // Assistant overlay
        subItem(
            key = "sub_assistant_overlay_model",
            group = groupAssistant,
            pageTitle = pageAssistantOverlay,
            title = stringResource(R.string.assistant_overlay_settings_model),
            icon = Icons.Rounded.ChatBubble,
            route = AppRoute.AssistantOverlaySettings,
            keywords = listOf("overlay", "assistant", "model", "悬浮", "系统助手模型", "助手模型"),
        ),
        // System enhancements
        subItem(
            key = "sub_enhance_xposed",
            group = groupPermissions,
            pageTitle = pageSystemEnhance,
            title = stringResource(R.string.capability_xposed_service),
            icon = Icons.Rounded.Security,
            route = AppRoute.SystemEnhance,
            keywords = listOf("xposed", "lsposed", "lsp", "module", "hook", "模块", "框架"),
        ),
        subItem(
            key = "sub_enhance_root",
            group = groupPermissions,
            pageTitle = pageSystemEnhance,
            title = stringResource(R.string.capability_root_features),
            icon = Icons.Rounded.Security,
            route = AppRoute.SystemEnhance,
            keywords = listOf("root", "su", "magisk", "kernelsu", "apatch", "权限", "超级用户"),
        ),
        subItem(
            key = "sub_enhance_system_hooks",
            group = groupPermissions,
            pageTitle = pageSystemEnhance,
            title = stringResource(R.string.capability_system_features),
            icon = Icons.Rounded.AccountTree,
            route = AppRoute.SystemEnhance,
            keywords = listOf("google", "hook", "accessibility", "无障碍", "系统功能"),
        ),
    )
}
