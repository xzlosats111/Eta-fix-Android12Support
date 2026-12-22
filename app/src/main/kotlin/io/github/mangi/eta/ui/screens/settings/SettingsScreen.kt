package io.github.mangi.eta.ui.screens.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.mangi.eta.BuildConfig
import io.github.mangi.eta.EtaApp
import io.github.mangi.eta.R
import io.github.mangi.eta.agent.accessibility.AccessibilityProtectionClient
import io.github.mangi.eta.agent.accessibility.AgentAccessibilityService
import io.github.mangi.eta.agent.voice.AssistantRoleHelper
import io.github.mangi.eta.config.PowerAssistantTarget
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.data.model.ReasoningEffort
import io.github.mangi.eta.data.model.StartupConversationMode
import io.github.mangi.eta.data.model.enabledModel
import io.github.mangi.eta.data.provider.BuiltinProviders
import io.github.mangi.eta.data.repository.ProviderRepository
import io.github.mangi.eta.data.repository.RuntimeConfigRepository
import io.github.mangi.eta.data.update.AppLatestRelease
import io.github.mangi.eta.data.update.AppUpdateChecker
import io.github.mangi.eta.ui.state.EnhancementSettingsHistory
import io.github.mangi.eta.ui.components.DialogActions
import io.github.mangi.eta.ui.components.LanguagePreference
import io.github.mangi.eta.ui.components.ScaffoldPage
import io.github.mangi.eta.ui.components.currentGlassOverlayBackdrop
import io.github.mangi.eta.ui.model.AgentModelPickerProjector
import io.github.mangi.eta.ui.navigation.AppRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.runtime.setValue

private data class IndexedSettingsItem(
    val entry: SettingsSearchEntry,
    val content: @Composable () -> Unit,
)

private data class SettingsSection(
    val key: String,
    val title: String,
    val items: List<IndexedSettingsItem>,
)

@Composable
private fun SettingsGroupCard(content: @Composable () -> Unit) {
    Card(
        modifier = Modifier
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
    ) {
        content()
    }
}

private data class SettingsSystemStatus(
    val accessibilityGranted: Boolean = false,
    val accessibilityProtectionEnabled: Boolean = false,
)

@Volatile
private var cachedSettingsSystemStatus: SettingsSystemStatus? = null

/**
 * 模块配置界面。
 *
 * 开关默认值由 [Prefs.Keys.BOOLEAN_DEFAULTS] 统一定义。Eta Runtime 自己消费的开关写入
 * App 本地配置；仅 Hook 消费的开关通过 RemotePreferences 提交到 LSPosed。
 */
@Composable
internal fun SettingsScreen(
    context: Context,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
    selectedRoute: AppRoute? = null,
) {
    SettingsPageContent(
        context = context,
        selectedRoute = selectedRoute,
        onNavigate = onNavigate,
        onBack = onBack,
    )
}

@Composable
private fun SettingsPageContent(
    context: Context,
    selectedRoute: AppRoute?,
    onNavigate: (AppRoute) -> Unit,
    onBack: () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val enhancementHistory = remember(context.applicationContext) { EnhancementSettingsHistory(context) }
    var hasConnectedFramework by remember { mutableStateOf(enhancementHistory.hasConnected) }

    // 无障碍状态走异步查询，避免首帧进入设置页时在主线程触发同步 Binder IPC。
    var systemStatus by remember {
        mutableStateOf(cachedSettingsSystemStatus ?: SettingsSystemStatus())
    }
    val accessibilityGranted = systemStatus.accessibilityGranted
    val accessibilityProtectionEnabled = systemStatus.accessibilityProtectionEnabled
    var accessibilityProtectionPending by remember { mutableStateOf(false) }

    // 关于组：版本信息与更新检查。结果对话框在列表外渲染，状态需要页面级 owner。
    val appVersionName = BuildConfig.VERSION_NAME
    val appVersionSummary = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
    val openUrl: (String) -> Unit = { url ->
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
    var checkingUpdate by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<AppLatestRelease?>(null) }
    var retainedUpdate by remember { mutableStateOf<AppLatestRelease?>(null) }
    if (availableUpdate != null) retainedUpdate = availableUpdate
    val checkForUpdate: () -> Unit = {
        if (!checkingUpdate) {
            checkingUpdate = true
            coroutineScope.launch {
                val release = runCatching {
                    withContext(Dispatchers.IO) { AppUpdateChecker.fetchLatest() }
                }.getOrNull()
                checkingUpdate = false
                when {
                    release == null -> Toast.makeText(
                        context.applicationContext,
                        context.getString(R.string.ui_update_check_failed),
                        Toast.LENGTH_SHORT,
                    ).show()
                    AppUpdateChecker.isNewer(release.version, appVersionName) -> availableUpdate = release
                    else -> Toast.makeText(
                        context.applicationContext,
                        context.getString(R.string.ui_update_already_latest),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    // Provider / Model 选中状态展示
    val initialProviders = remember { ProviderRepository.cachedProviders() }
    val initialProviderId = remember { RuntimeConfigRepository.cachedSelectedProviderId() }
    val initialModelId = remember { RuntimeConfigRepository.cachedSelectedModelId() }
    val initialStartupMode = remember {
        RuntimeConfigRepository.cachedStartupConversationMode()
            ?: StartupConversationMode.NEW_CONVERSATION
    }
    val providers by ProviderRepository.providersFlow().collectAsStateWithLifecycle(initialValue = initialProviders)
    val selectedProviderId by RuntimeConfigRepository.selectedProviderIdFlow()
        .collectAsStateWithLifecycle(initialValue = initialProviderId)
    val selectedModelId by RuntimeConfigRepository.selectedModelIdFlow()
        .collectAsStateWithLifecycle(initialValue = initialModelId)
    val startupConversationMode by RuntimeConfigRepository.startupConversationModeFlow()
        .collectAsStateWithLifecycle(initialValue = initialStartupMode)
    val startupConversationModes = StartupConversationMode.entries
    val startupConversationItems = listOf(
        stringResource(R.string.settings_startup_conversation_new),
        stringResource(R.string.settings_startup_conversation_resume),
    )
    val onStartupConversationModeSelect: (Int) -> Unit = { index ->
        startupConversationModes.getOrNull(index)?.let { mode ->
            coroutineScope.launch {
                RuntimeConfigRepository.setStartupConversationMode(mode)
            }
        }
    }
    val selectedProvider = remember(providers, selectedProviderId) {
        providers.find { it.id == selectedProviderId }
    }
    val selectedModel = remember(selectedProvider, selectedModelId) {
        selectedProvider?.models?.find { it.id == selectedModelId }
    }
    val providerSummary = selectedProvider?.let { provider ->
        val providerDisplayName = BuiltinProviders.defaultNameRes(provider.id, provider.name)?.let { stringResource(it) } ?: provider.name
        "$providerDisplayName / ${selectedModel?.displayName ?: stringResource(R.string.settings_model_not_selected)}"
    } ?: stringResource(R.string.settings_not_configured)

    // prefs 绑定到 XposedService：service 到达时切换到 RemotePreferences（跨进程提交到
    // LSPosed 数据库）；未就绪时保持 null，UI 禁止修改。
    var prefs by remember {
        mutableStateOf(Prefs.cachedRemotePreferencesForUi(EtaApp.serviceInstance))
    }
    val agentPrefs = remember { Prefs.localAgentPreferences() }
    val pickerState = remember(providers, selectedProviderId, selectedModelId) {
        AgentModelPickerProjector.project(providers, selectedProviderId, selectedModelId)
    }
    val effectivePrimary = remember(providers, pickerState.selectedModel?.id) {
        providers.enabledModel(pickerState.selectedModel?.id)
    }
    val effectiveCapabilities = remember(effectivePrimary) {
        effectivePrimary?.let { (provider, model) ->
            RuntimeConfigRepository.reasoningCapabilities(provider, model)
        }
    }
    val effortOptions = remember(effectiveCapabilities) {
        effectiveCapabilities?.selectableEfforts.orEmpty()
    }
    val providerDefaultLabel = stringResource(R.string.conversation_title_settings_reasoning_provider_default)
    val effortLabels = remember(effortOptions, providerDefaultLabel) {
        effortOptions.map { effort ->
            when (effort) {
                ReasoningEffort.DEFAULT -> providerDefaultLabel
                else -> effort.displayName
            }
        }
    }
    var savedDefaultEffort by remember(agentPrefs) {
        mutableStateOf(Prefs.defaultReasoningEffort(agentPrefs))
    }
    DisposableEffect(agentPrefs) {
        val targetPrefs = agentPrefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changedPrefs, key ->
            if (key == Prefs.Keys.AGENT_DEFAULT_REASONING_EFFORT) {
                savedDefaultEffort = Prefs.defaultReasoningEffort(changedPrefs)
            }
        }
        targetPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { targetPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val effectiveSelectedEffort = remember(effectiveCapabilities, savedDefaultEffort) {
        effectiveCapabilities?.normalize(savedDefaultEffort) ?: ReasoningEffort.DEFAULT
    }
    val selectedEffortIndex = remember(effortOptions, effectiveSelectedEffort) {
        effortOptions.indexOf(effectiveSelectedEffort).takeIf { it >= 0 } ?: 0
    }
    val onDefaultEffortSelect: (Int) -> Unit = { index ->
        val chosen = effortOptions.getOrNull(index)
        val targetPrefs = agentPrefs
        if (chosen != null && targetPrefs != null) {
            if (putStringSync(targetPrefs, Prefs.Keys.AGENT_DEFAULT_REASONING_EFFORT, chosen.wireValue)) {
                savedDefaultEffort = chosen
                Prefs.reconcileAgentPreferences(EtaApp.serviceInstance)
            } else {
                Toast.makeText(
                    context.applicationContext,
                    context.getString(R.string.settings_write_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }
    val defaultEffortTitle = stringResource(R.string.settings_default_reasoning_effort)
    val defaultEffortUnsupported = stringResource(R.string.conversation_title_settings_reasoning_unsupported)
    val defaultEffortEnabled = agentPrefs != null && effortOptions.size > 1
    var powerAssistantTarget by remember(prefs) {
        mutableStateOf(prefs?.let(Prefs::powerAssistantTarget) ?: enhancementHistory.powerTarget())
    }
    val openAssistantSettings: () -> Unit = {
        if (!AssistantRoleHelper.openSystemSettings(context)) {
            Toast.makeText(context, context.getString(R.string.settings_open_assistant_failed), Toast.LENGTH_SHORT).show()
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val refreshSystemStatuses: () -> Unit = {
        coroutineScope.launch {
            val snapshot = withContext(Dispatchers.IO) {
                SettingsSystemStatus(
                    accessibilityGranted = isAgentAccessibilityEnabled(context),
                    accessibilityProtectionEnabled = AccessibilityProtectionClient.isEnabled(context),
                )
            }
            cachedSettingsSystemStatus = snapshot
            systemStatus = snapshot
        }
    }
    LaunchedEffect(Unit) {
        refreshSystemStatuses()
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshSystemStatuses()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(prefs) {
        val targetPrefs = prefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changedPrefs, key ->
            if (key == Prefs.Keys.POWER_KEY_ASSISTANT_TARGET || key == Prefs.Keys.POWER_KEY_TAKEOVER) {
                powerAssistantTarget = Prefs.powerAssistantTarget(changedPrefs)
            }
        }
        targetPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { targetPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    DisposableEffect(Unit) {
        var lastService = EtaApp.serviceInstance
        val initialCached = Prefs.cachedRemotePreferencesForUi(lastService)
        if (initialCached != null) {
            prefs = initialCached
            hasConnectedFramework = true
        }
        val listener = object : EtaApp.ServiceStateListener {
            override fun onServiceStateChanged(service: io.github.libxposed.service.XposedService?) {
                if (service === lastService && prefs != null) return
                lastService = service
                coroutineScope.launch {
                    val resolvedPrefs = withContext(Dispatchers.IO) {
                        Prefs.remotePreferencesForUi(service).also { connected ->
                            if (connected != null) {
                                enhancementHistory.captureConnected(connected)
                            }
                            Prefs.reconcileAgentPreferences(service)
                            RuntimeConfigRepository.ensureDefaults(service)
                        }
                    }
                    prefs = resolvedPrefs
                    if (resolvedPrefs != null) {
                        hasConnectedFramework = true
                    }
                }
            }
        }
        EtaApp.addServiceStateListener(listener, notifyImmediately = initialCached == null)
        onDispose { EtaApp.removeServiceStateListener(listener) }
    }
    val powerAssistantTargets = PowerAssistantTarget.entries
    val powerAssistantItems = powerAssistantTargets.map { target -> target.displayName() }
    val onPowerTargetSelect: (Int) -> Unit = { index ->
        val target = powerAssistantTargets.getOrNull(index)
        val targetPrefs = prefs
        if (target != null && targetPrefs != null) {
            if (putStringSync(
                    prefs = targetPrefs,
                    key = Prefs.Keys.POWER_KEY_ASSISTANT_TARGET,
                    value = target.persistedValue,
                )
            ) {
                powerAssistantTarget = target
                enhancementHistory.recordCommittedTarget(target)
            } else {
                Toast.makeText(
                    context.applicationContext,
                    context.getString(R.string.settings_write_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }
    val onAccessibilityProtectionToggle: (Boolean) -> Unit = { enabled ->
        if (!accessibilityProtectionPending) {
            accessibilityProtectionPending = true
            AccessibilityProtectionClient.setEnabled(
                context = context,
                enabled = enabled,
            ) { result ->
                accessibilityProtectionPending = false
                val updated = systemStatus.copy(
                    accessibilityProtectionEnabled = result.enabled,
                    accessibilityGranted = isAgentAccessibilityEnabled(context),
                )
                cachedSettingsSystemStatus = updated
                systemStatus = updated
                val failureMessage = when (result.status) {
                    AccessibilityProtectionClient.ControlStatus.APPLIED -> null
                    AccessibilityProtectionClient.ControlStatus.UNAVAILABLE ->
                        context.getString(R.string.accessibility_protection_unavailable)
                    AccessibilityProtectionClient.ControlStatus.REJECTED ->
                        context.getString(R.string.accessibility_protection_rejected)
                }
                if (failureMessage != null) {
                    Toast.makeText(
                        context.applicationContext,
                        failureMessage,
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        }
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    val subPageSearchItems = rememberSettingsSubPageSearchItems()

    val groupLlm = stringResource(R.string.settings_llm_providers)
    val groupConversation = stringResource(R.string.settings_conversation_memory)
    val groupExtensions = stringResource(R.string.settings_extensions)
    val groupTools = stringResource(R.string.ui_tool_a72ef1)
    val groupGeneral = stringResource(R.string.settings_general)
    val groupAssistant = stringResource(R.string.ui_system_assistant_takes_over_f46043)
    val groupCircleToSearch = stringResource(R.string.ui_search_in_one_turn_179584)
    val groupPermissions = stringResource(R.string.settings_permissions_enhancements)
    val groupAbout = stringResource(R.string.ui_about_bed172)

    val titleModelProvider = stringResource(R.string.ui_model_provider_e8c7f5)
    val titleStartupConversation = stringResource(R.string.settings_startup_conversation)
    val titleAutoCompaction = stringResource(R.string.settings_auto_compaction)
    val summaryAutoCompaction = stringResource(R.string.settings_auto_compaction_summary)
    val titleConversationTitle = stringResource(R.string.conversation_title_settings_title)
    val titleMemory = stringResource(R.string.ui_memory_b55ff5)
    val titleSkills = stringResource(R.string.route_skills)
    val summarySkills = stringResource(R.string.settings_skills_summary)
    val titleMcpServers = stringResource(R.string.route_mcp_servers)
    val summaryMcpServers = stringResource(R.string.settings_mcp_servers_summary)
    val titleSubagents = stringResource(R.string.ui_misc_route_subagents)
    val summarySubagents = stringResource(R.string.settings_subagents_summary)
    val titleCharacters = stringResource(R.string.conversation_dock_characters)
    val summaryCharacters = stringResource(R.string.settings_characters_summary)
    val titleScheduledTasks = stringResource(R.string.route_scheduled_tasks)
    val titleToolsList = stringResource(R.string.settings_tools_list)
    val titleWebTools = stringResource(R.string.web_tools_settings_title)
    val titleImageGen = stringResource(R.string.image_gen_settings_title)
    val titleVirtualDisplay = stringResource(R.string.settings_virtual_display_title)
    val summaryVirtualDisplay = stringResource(R.string.settings_virtual_display_summary)
    val titleLinuxEnv = stringResource(R.string.ui_linux_tool_environment_314d22)
    val titleAppearance = stringResource(R.string.appearance_title)
    val summaryAppearance = stringResource(R.string.appearance_summary)
    val titleSpeech = stringResource(R.string.speech_settings_title)
    val titleLanguage = stringResource(R.string.settings_language)
    val titleKeepScreenOn = stringResource(R.string.settings_keep_screen_on)
    val titleDataBackup = stringResource(R.string.data_backup_title)
    val titleSystemAssistant = stringResource(R.string.ui_eta_system_assistant_003e9b)
    val titleAssistantOverlay = stringResource(R.string.assistant_overlay_settings_title)
    val titlePowerButton = stringResource(R.string.ui_long_press_the_power_button_1958d0)
    val titleAutoDefaultAssistant = stringResource(R.string.ui_automatically_set_default_assistant_f86963)
    val summaryAutoDefaultAssistant = stringResource(R.string.settings_auto_default_assistant_summary)
    val titleGestureBarCts = stringResource(R.string.ui_long_press_on_the_gesture_bar_triggers_a_circle_to_s_b80117)
    val titleDoubleFingerCts = stringResource(R.string.ui_long_press_with_two_fingers_to_trigger_a_circle_sear_ab597a)
    val titlePermissionHealth = stringResource(R.string.ui_permission_health_3048bb)
    val titleAccessibility = stringResource(R.string.ui_accessibility_enhancement_tools_8fd257)
    val titleEnforceAccessibility = stringResource(R.string.ui_enforce_accessibility_55e838)
    val summaryEnforceAccessibility = stringResource(R.string.settings_enforce_accessibility_summary)
    val titleSystemEnhance = stringResource(R.string.capability_enhancements)
    val titleAboutVersion = stringResource(R.string.ui_about_version_title)
    val titleAboutUpdate = stringResource(R.string.ui_about_update_title)
    val titleAboutFeedback = stringResource(R.string.ui_about_feedback_title)
    val titleAboutGithub = stringResource(R.string.ui_about_github_star_title)
    val summaryAboutGithub = stringResource(R.string.ui_about_github_star_hint)
    val showFrameworkItems = prefs != null || hasConnectedFramework

    val sections = buildList {
        add(
            SettingsSection(
                key = "section_agent",
                title = groupLlm,
                items = listOf(
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "llm_providers",
                            group = groupLlm,
                            title = titleModelProvider,
                            summary = providerSummary,
                            keywords = listOf("provider", "model", "api", "key", "base url", "claude", "openai", "gemini", "供应商", "模型", "请求体", "请求头", "max_tokens"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleModelProvider,
                                summary = providerSummary,
                                onClick = { onNavigate(AppRoute.ModelProviders) },
                                holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.ModelProviders),
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "llm_default_effort",
                            group = groupLlm,
                            title = defaultEffortTitle,
                            summary = if (effortOptions.size > 1) "" else defaultEffortUnsupported,
                            keywords = listOf("effort", "reasoning", "thinking", "off", "low", "medium", "high", "xhigh", "max", "思考强度", "推理强度", "深度思考"),
                        ),
                        content = {
                            if (effortOptions.size > 1) {
                                GlassDropdownPreference(
                                    title = defaultEffortTitle,
                                    items = effortLabels,
                                    selectedIndex = selectedEffortIndex,
                                    backdrop = currentGlassOverlayBackdrop(),
                                    enabled = defaultEffortEnabled,
                                    onSelectedIndexChange = onDefaultEffortSelect,
                                )
                            } else {
                                BasicComponent(
                                    title = defaultEffortTitle,
                                    summary = defaultEffortUnsupported,
                                    enabled = false,
                                )
                            }
                        },
                    ),
                ),
            ),
        )
        add(
            SettingsSection(
                key = "section_conversation_memory",
                title = groupConversation,
                items = listOf(
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "conv_startup_mode",
                            group = groupConversation,
                            title = titleStartupConversation,
                            keywords = listOf("startup", "cold start", "launch", "new chat", "last chat", "启动", "冷启动", "新建对话", "上次对话"),
                        ),
                        content = {
                            GlassDropdownPreference(
                                title = titleStartupConversation,
                                items = startupConversationItems,
                                selectedIndex = startupConversationModes.indexOf(startupConversationMode).coerceAtLeast(0),
                                backdrop = currentGlassOverlayBackdrop(),
                                onSelectedIndexChange = onStartupConversationModeSelect,
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "conv_auto_compaction",
                            group = groupConversation,
                            title = titleAutoCompaction,
                            summary = summaryAutoCompaction,
                            keywords = listOf("compact", "compaction", "compress", "context", "自动压缩", "压缩", "上下文"),
                        ),
                        content = {
                            SwitchPref(
                                context = context,
                                prefs = agentPrefs,
                                title = titleAutoCompaction,
                                summary = summaryAutoCompaction,
                                key = Prefs.Keys.AGENT_AUTO_COMPACTION_ENABLED,
                                history = enhancementHistory,
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "conv_title_settings",
                            group = groupConversation,
                            title = titleConversationTitle,
                            keywords = listOf("title", "conversation", "auto", "标题", "会话标题"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleConversationTitle,
                                onClick = { onNavigate(AppRoute.ConversationTitleSettings) },
                                holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.ConversationTitleSettings),
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "conv_memory",
                            group = groupConversation,
                            title = titleMemory,
                            keywords = listOf("memory", "remember", "记忆", "长期记忆"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleMemory,
                                onClick = { onNavigate(AppRoute.Memory) },
                                holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.Memory),
                            )
                        },
                    ),
                ),
            ),
        )
        add(
            SettingsSection(
                key = "section_extensions",
                title = groupExtensions,
                items = listOf(
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "ext_skills",
                            group = groupExtensions,
                            title = titleSkills,
                            summary = summarySkills,
                            keywords = listOf("skill", "skills", "技能"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleSkills,
                                summary = summarySkills,
                                onClick = { onNavigate(AppRoute.Skills) },
                                holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.Skills),
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "ext_mcp",
                            group = groupExtensions,
                            title = titleMcpServers,
                            summary = summaryMcpServers,
                            keywords = listOf("mcp", "server", "servers", "oauth", "工具服务", "协议"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleMcpServers,
                                summary = summaryMcpServers,
                                onClick = { onNavigate(AppRoute.McpServers) },
                                holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.McpServers),
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "ext_subagents",
                            group = groupExtensions,
                            title = titleSubagents,
                            summary = summarySubagents,
                            keywords = listOf("subagent", "agent", "子代理", "多代理", "子智能体"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleSubagents,
                                summary = summarySubagents,
                                onClick = { onNavigate(AppRoute.Subagents) },
                                holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.Subagents),
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "ext_characters",
                            group = groupExtensions,
                            title = titleCharacters,
                            summary = summaryCharacters,
                            keywords = listOf("character", "persona", "role", "prompt", "角色", "人设"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleCharacters,
                                summary = summaryCharacters,
                                onClick = { onNavigate(AppRoute.Characters) },
                                holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.Characters),
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "ext_scheduled_tasks",
                            group = groupExtensions,
                            title = titleScheduledTasks,
                            keywords = listOf("schedule", "cron", "timer", "task", "定时", "计划任务", "提醒"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleScheduledTasks,
                                onClick = { onNavigate(AppRoute.ScheduledTasks) },
                                holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.ScheduledTasks),
                            )
                        },
                    ),
                ),
            ),
        )
        add(
            SettingsSection(
                key = "section_tools",
                title = groupTools,
                items = listOf(
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "tools_list",
                            group = groupTools,
                            title = titleToolsList,
                            keywords = listOf("tool", "tools", "capability", "internet", "browser", "terminal", "device", "工具", "总开关", "联网", "终端", "设备"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleToolsList,
                                onClick = { onNavigate(AppRoute.Tools) },
                                holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.Tools),
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "tools_web",
                            group = groupTools,
                            title = titleWebTools,
                            keywords = listOf("web", "search", "fetch", "browser", "联网", "搜索", "网页抓取"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleWebTools,
                                onClick = { onNavigate(AppRoute.WebToolsSettings) },
                                holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.WebToolsSettings),
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "tools_image_gen",
                            group = groupTools,
                            title = titleImageGen,
                            keywords = listOf("image", "draw", "gen", "生图", "画图", "图片生成"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleImageGen,
                                onClick = { onNavigate(AppRoute.ImageGenSettings) },
                                holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.ImageGenSettings),
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "tools_virtual_display",
                            group = groupTools,
                            title = titleVirtualDisplay,
                            summary = summaryVirtualDisplay,
                            keywords = listOf("virtual", "display", "screen", "虚拟屏", "后台屏幕"),
                        ),
                        content = {
                            SwitchPref(
                                context = context,
                                prefs = agentPrefs,
                                title = titleVirtualDisplay,
                                summary = summaryVirtualDisplay,
                                key = Prefs.Keys.AGENT_VIRTUAL_DISPLAY_ENABLED,
                                history = enhancementHistory,
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "tools_linux_env",
                            group = groupTools,
                            title = titleLinuxEnv,
                            keywords = listOf("linux", "terminal", "shell", "rootfs", "workspace", "环境", "终端", "工具环境"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleLinuxEnv,
                                onClick = { onNavigate(AppRoute.LinuxEnvironment) },
                                holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.LinuxEnvironment),
                            )
                        },
                    ),
                ),
            ),
        )
        add(
            SettingsSection(
                key = "section_general",
                title = groupGeneral,
                items = listOf(
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "general_appearance",
                            group = groupGeneral,
                            title = titleAppearance,
                            summary = summaryAppearance,
                            keywords = listOf("theme", "appearance", "dark", "light", "color", "monet", "blur", "外观", "主题", "配色", "模糊"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleAppearance,
                                summary = summaryAppearance,
                                onClick = { onNavigate(AppRoute.AppearanceSettings) },
                                holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.AppearanceSettings),
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "general_speech",
                            group = groupGeneral,
                            title = titleSpeech,
                            keywords = listOf("speech", "voice", "tts", "asr", "stt", "语音", "播报", "识别", "合成"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleSpeech,
                                onClick = { onNavigate(AppRoute.SpeechSettings) },
                                holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.SpeechSettings),
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "general_language",
                            group = groupGeneral,
                            title = titleLanguage,
                            keywords = listOf("language", "locale", "i18n", "english", "chinese", "中文", "英文", "语言"),
                        ),
                        content = { LanguagePreference() },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "general_keep_screen_on",
                            group = groupGeneral,
                            title = titleKeepScreenOn,
                            keywords = listOf("screen", "awake", "wake", "常亮", "保持屏幕常亮", "息屏"),
                        ),
                        content = {
                            SwitchPref(
                                context = context,
                                prefs = agentPrefs,
                                title = titleKeepScreenOn,
                                key = Prefs.Keys.AGENT_KEEP_SCREEN_ON_ENABLED,
                                history = enhancementHistory,
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "general_data_backup",
                            group = groupGeneral,
                            title = titleDataBackup,
                            keywords = listOf("backup", "export", "import", "restore", "data", "备份", "导出", "导入", "恢复"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleDataBackup,
                                onClick = { onNavigate(AppRoute.DataBackup) },
                                holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.DataBackup),
                            )
                        },
                    ),
                ),
            ),
        )
        add(
            SettingsSection(
                key = "section_assistant_takeover",
                title = groupAssistant,
                items = buildList {
                    add(
                        IndexedSettingsItem(
                            entry = SettingsSearchEntry(
                                key = "assistant_system",
                                group = groupAssistant,
                                title = titleSystemAssistant,
                                keywords = listOf("assistant", "default", "role", "系统助手", "默认助理"),
                            ),
                            content = {
                                ArrowPreference(
                                    title = titleSystemAssistant,
                                    onClick = openAssistantSettings,
                                )
                            },
                        ),
                    )
                    add(
                        IndexedSettingsItem(
                            entry = SettingsSearchEntry(
                                key = "assistant_overlay",
                                group = groupAssistant,
                                title = titleAssistantOverlay,
                                keywords = listOf("overlay", "floating", "assistant", "悬浮", "助手界面", "对话浮窗"),
                            ),
                            content = {
                                ArrowPreference(
                                    title = titleAssistantOverlay,
                                    onClick = { onNavigate(AppRoute.AssistantOverlaySettings) },
                                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.AssistantOverlaySettings),
                                )
                            },
                        ),
                    )
                    if (showFrameworkItems) {
                        add(
                            IndexedSettingsItem(
                                entry = SettingsSearchEntry(
                                    key = "assistant_power_button",
                                    group = groupAssistant,
                                    title = titlePowerButton,
                                    keywords = listOf("power", "button", "long press", "电源键", "长按电源键"),
                                ),
                                content = {
                                    GlassDropdownPreference(
                                        title = titlePowerButton,
                                        items = powerAssistantItems,
                                        selectedIndex = powerAssistantTargets.indexOf(powerAssistantTarget),
                                        backdrop = currentGlassOverlayBackdrop(),
                                        onSelectedIndexChange = onPowerTargetSelect,
                                        enabled = prefs != null,
                                    )
                                },
                            ),
                        )
                        add(
                            IndexedSettingsItem(
                                entry = SettingsSearchEntry(
                                    key = "assistant_auto_default",
                                    group = groupAssistant,
                                    title = titleAutoDefaultAssistant,
                                    summary = summaryAutoDefaultAssistant,
                                    keywords = listOf("default", "assistant", "auto", "默认助理", "自动设置"),
                                ),
                                content = {
                                    SwitchPref(
                                        context = context,
                                        prefs = prefs,
                                        title = titleAutoDefaultAssistant,
                                        summary = summaryAutoDefaultAssistant,
                                        key = Prefs.Keys.ASSISTANT_AUTO_CONFIG,
                                    )
                                },
                            ),
                        )
                    }
                },
            ),
        )
        if (showFrameworkItems) {
            add(
                SettingsSection(
                    key = "section_circle_to_search",
                    title = groupCircleToSearch,
                    items = listOf(
                        IndexedSettingsItem(
                            entry = SettingsSearchEntry(
                                key = "cts_gesture_bar",
                                group = groupCircleToSearch,
                                title = titleGestureBarCts,
                                keywords = listOf("circle", "search", "gesture", "bar", "即圈即搜", "手势条", "小横条"),
                            ),
                            content = {
                                SwitchPref(
                                    context = context,
                                    prefs = prefs,
                                    title = titleGestureBarCts,
                                    key = Prefs.Keys.GESTURE_BAR_CIRCLE_TO_SEARCH,
                                )
                            },
                        ),
                        IndexedSettingsItem(
                            entry = SettingsSearchEntry(
                                key = "cts_double_finger",
                                group = groupCircleToSearch,
                                title = titleDoubleFingerCts,
                                keywords = listOf("circle", "search", "two finger", "double finger", "即圈即搜", "双指", "长按"),
                            ),
                            content = {
                                SwitchPref(
                                    context = context,
                                    prefs = prefs,
                                    title = titleDoubleFingerCts,
                                    key = Prefs.Keys.DOUBLE_FINGER_CIRCLE_TO_SEARCH,
                                )
                            },
                        ),
                    ),
                ),
            )
        }
        add(
            SettingsSection(
                key = "section_permissions",
                title = groupPermissions,
                items = buildList {
                    add(
                        IndexedSettingsItem(
                            entry = SettingsSearchEntry(
                                key = "perm_health",
                                group = groupPermissions,
                                title = titlePermissionHealth,
                                keywords = listOf("permission", "health", "check", "权限", "检查", "状态"),
                            ),
                            content = {
                                ArrowPreference(
                                    title = titlePermissionHealth,
                                    onClick = { onNavigate(AppRoute.Permissions) },
                                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.Permissions),
                                )
                            },
                        ),
                    )
                    add(
                        IndexedSettingsItem(
                            entry = SettingsSearchEntry(
                                key = "perm_accessibility",
                                group = groupPermissions,
                                title = titleAccessibility,
                                keywords = listOf("accessibility", "a11y", "service", "无障碍", "辅助功能"),
                            ),
                            content = {
                                ArrowPreference(
                                    title = titleAccessibility,
                                    endActions = {
                                        val enabled = accessibilityGranted || AgentAccessibilityService.isAvailable()
                                        Text(
                                            text = stringResource(
                                                if (enabled) R.string.status_enabled else R.string.status_disabled,
                                            ),
                                            fontSize = MiuixTheme.textStyles.body2.fontSize,
                                            color = if (enabled) {
                                                MiuixTheme.colorScheme.onSurfaceVariantActions
                                            } else {
                                                MiuixTheme.colorScheme.primary
                                            },
                                        )
                                    },
                                    onClick = {
                                        runCatching {
                                            context.startActivity(
                                                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                                            )
                                        }
                                    },
                                )
                            },
                        ),
                    )
                    if (showFrameworkItems) {
                        add(
                            IndexedSettingsItem(
                                entry = SettingsSearchEntry(
                                    key = "perm_enforce_accessibility",
                                    group = groupPermissions,
                                    title = titleEnforceAccessibility,
                                    summary = summaryEnforceAccessibility,
                                    keywords = listOf("accessibility", "enforce", "keep alive", "无障碍", "强制保持", "保活"),
                                ),
                                content = {
                                    SwitchPreference(
                                        title = titleEnforceAccessibility,
                                        summary = summaryEnforceAccessibility,
                                        checked = accessibilityProtectionEnabled,
                                        onCheckedChange = onAccessibilityProtectionToggle,
                                        enabled = prefs != null && !accessibilityProtectionPending,
                                    )
                                },
                            ),
                        )
                    }
                    add(
                        IndexedSettingsItem(
                            entry = SettingsSearchEntry(
                                key = "perm_system_enhance",
                                group = groupPermissions,
                                title = titleSystemEnhance,
                                keywords = listOf("enhance", "xposed", "lsposed", "root", "hook", "系统增强", "增强"),
                            ),
                            content = {
                                ArrowPreference(
                                    title = titleSystemEnhance,
                                    onClick = { onNavigate(AppRoute.SystemEnhance) },
                                    holdDownState = selectedRoute.matchesSettingsEntry(AppRoute.SystemEnhance),
                                )
                            },
                        ),
                    )
                },
            ),
        )
        add(
            SettingsSection(
                key = "section_about",
                title = groupAbout,
                items = listOf(
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "about_version",
                            group = groupAbout,
                            title = titleAboutVersion,
                            summary = appVersionSummary,
                            keywords = listOf("version", "build", "about", "版本", "版本号", "关于"),
                        ),
                        content = {
                            BasicComponent(
                                title = titleAboutVersion,
                                summary = appVersionSummary,
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "about_update",
                            group = groupAbout,
                            title = titleAboutUpdate,
                            keywords = listOf("update", "release", "check", "更新", "检查更新", "新版本"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleAboutUpdate,
                                summary = if (checkingUpdate) {
                                    stringResource(R.string.ui_about_update_checking)
                                } else {
                                    null
                                },
                                enabled = !checkingUpdate,
                                onClick = checkForUpdate,
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "about_feedback",
                            group = groupAbout,
                            title = titleAboutFeedback,
                            keywords = listOf("feedback", "issue", "bug", "report", "反馈", "问题"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleAboutFeedback,
                                onClick = { openUrl("https://github.com/Mangi-11/Eta/issues") },
                            )
                        },
                    ),
                    IndexedSettingsItem(
                        entry = SettingsSearchEntry(
                            key = "about_github",
                            group = groupAbout,
                            title = titleAboutGithub,
                            summary = summaryAboutGithub,
                            keywords = listOf("github", "star", "source", "repo", "源码", "开源"),
                        ),
                        content = {
                            ArrowPreference(
                                title = titleAboutGithub,
                                summary = summaryAboutGithub,
                                onClick = { openUrl("https://github.com/Mangi-11/Eta") },
                            )
                        },
                    ),
                ),
            ),
        )
    }

    val allSearchItems = sections.flatMap { it.items } + subPageSearchItems.map { subItem ->
        IndexedSettingsItem(
            entry = subItem.entry,
            content = {
                ArrowPreference(
                    title = subItem.entry.title,
                    summary = subItem.entry.summary,
                    onClick = { onNavigate(subItem.route) },
                    holdDownState = selectedRoute.matchesSettingsEntry(subItem.route),
                )
            },
        )
    }
    val searchItemsByKey = allSearchItems.associateBy { it.entry.key }
    val matchedEntries = remember(allSearchItems, searchQuery) {
        SettingsSearchMatcher.filter(
            entries = allSearchItems.map { it.entry },
            rawQuery = searchQuery,
        )
    }
    val isSearching = searchQuery.isNotBlank()

    ScaffoldPage(
        title = stringResource(R.string.ui_set_up_7debf9),
        onBack = onBack,
        overlay = {
            val activeUpdate = availableUpdate ?: retainedUpdate
            GlassDialog(
                show = availableUpdate != null,
                backdrop = currentGlassOverlayBackdrop(),
                title = stringResource(R.string.ui_update_available_title),
                summary = activeUpdate?.let { update ->
                    stringResource(R.string.ui_update_available_message, update.version, appVersionName)
                },
                onDismissRequest = { availableUpdate = null },
                onDismissFinished = { if (availableUpdate == null) retainedUpdate = null },
            ) {
                DialogActions(
                    confirmText = stringResource(R.string.ui_update_go_download),
                    confirmEnabled = activeUpdate != null,
                    onCancel = { availableUpdate = null },
                    onConfirm = {
                        val target = activeUpdate
                        availableUpdate = null
                        if (target != null) openUrl(target.url)
                    },
                )
            }
        },
    ) {
        item(key = "settings_search") {
            InputField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                onSearch = {},
                expanded = false,
                onExpandedChange = {},
                label = stringResource(R.string.settings_search_hint),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .padding(top = 4.dp, bottom = 12.dp),
            )
        }

        if (isSearching) {
            item(key = "search_results_title") {
                SmallTitle(stringResource(R.string.settings_search_results_count, matchedEntries.size))
            }
            item(key = "search_results") {
                SettingsGroupCard {
                    if (matchedEntries.isEmpty()) {
                        BasicComponent(
                            title = stringResource(R.string.settings_search_empty_title),
                            summary = stringResource(R.string.settings_search_empty_summary),
                        )
                    } else {
                        matchedEntries.forEach { entry ->
                            searchItemsByKey[entry.key]?.let { item ->
                                key(entry.key) {
                                    item.content()
                                }
                            }
                        }
                    }
                }
            }
        } else {
            sections.forEach { section ->
                item(key = "${section.key}_title") {
                    SmallTitle(section.title)
                }
                item(key = section.key) {
                    SettingsGroupCard {
                        section.items.forEach { item ->
                            key(item.entry.key) {
                                item.content()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwitchPref(
    context: Context,
    prefs: SharedPreferences?,
    title: String,
    summary: String? = null,
    key: String,
    history: EnhancementSettingsHistory = remember(context.applicationContext) {
        EnhancementSettingsHistory(context)
    },
) {
    val enabled = prefs != null
    val default = Prefs.Keys.BOOLEAN_DEFAULTS[key] ?: true
    var checked by remember(prefs, key) {
        mutableStateOf(prefs?.getBoolean(key, default) ?: history.checked(key, default))
    }
    DisposableEffect(prefs, key) {
        val targetPrefs = prefs ?: return@DisposableEffect onDispose {}
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changedPrefs, changedKey ->
            if (changedKey == key) {
                checked = changedPrefs.getBoolean(key, default)
            }
        }
        targetPrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { targetPrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val onToggle: (Boolean) -> Unit = { value ->
        val targetPrefs = prefs
        if (targetPrefs != null) {
            if (putBooleanSync(targetPrefs, key, value)) {
                checked = value
                history.recordCommittedBoolean(key, value)
                if (key in Prefs.Keys.LOCAL_AGENT_KEYS) {
                    Prefs.reconcileAgentPreferences(EtaApp.serviceInstance)
                }
            } else {
                Toast.makeText(
                    context.applicationContext,
                    context.getString(R.string.settings_write_failed),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    SwitchPreference(
        title = title,
        summary = summary,
        checked = checked,
        onCheckedChange = onToggle,
        enabled = enabled,
    )
}

private fun putBooleanSync(
    prefs: SharedPreferences,
    key: String,
    value: Boolean,
): Boolean =
    runCatching { prefs.edit().putBoolean(key, value).commit() }.getOrDefault(false)

private fun putStringSync(
    prefs: SharedPreferences,
    key: String,
    value: String,
): Boolean =
    runCatching { prefs.edit().putString(key, value).commit() }.getOrDefault(false)

@Composable
private fun PowerAssistantTarget.displayName(): String =
    when (this) {
        PowerAssistantTarget.OEM -> stringResource(R.string.power_assistant_system_default)
        PowerAssistantTarget.GEMINI -> "Gemini"
        PowerAssistantTarget.ETA -> "Eta"
    }

private fun isAgentAccessibilityEnabled(context: Context): Boolean {
    val expected = ComponentName(
        context,
        AgentAccessibilityService::class.java,
    ).flattenToString()
    val enabledServices = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ).orEmpty()
    return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) }
}

internal fun AppRoute?.matchesSettingsEntry(entry: AppRoute): Boolean =
    this?.settingsMasterEntry() == entry

private fun AppRoute.settingsMasterEntry(): AppRoute? = when (this) {
    AppRoute.ModelProviders,
    is AppRoute.ModelProviderDetail,
    is AppRoute.ModelProviderNew,
    is AppRoute.ModelEditor,
    AppRoute.CommunityCatalog,
    is AppRoute.CommunityCatalogProvider,
    -> AppRoute.ModelProviders

    AppRoute.ConversationTitleSettings -> AppRoute.ConversationTitleSettings
    AppRoute.Memory -> AppRoute.Memory
    AppRoute.Skills -> AppRoute.Skills

    AppRoute.McpServers,
    is AppRoute.McpServerDetail,
    AppRoute.McpServerHost,
    AppRoute.McpServerCalls,
    -> AppRoute.McpServers

    AppRoute.Subagents -> AppRoute.Subagents

    AppRoute.Characters,
    is AppRoute.CharacterDetail,
    is AppRoute.CharacterEditor,
    AppRoute.CharacterPersona,
    is AppRoute.CharacterMemory,
    -> AppRoute.Characters

    AppRoute.ScheduledTasks,
    is AppRoute.ScheduledTaskDetail,
    is AppRoute.ScheduledTaskEditor,
    -> AppRoute.ScheduledTasks

    AppRoute.Tools -> AppRoute.Tools
    AppRoute.WebToolsSettings -> AppRoute.WebToolsSettings

    AppRoute.ImageGenSettings,
    AppRoute.ImageGenGallery,
    -> AppRoute.ImageGenSettings

    AppRoute.LinuxEnvironment,
    AppRoute.SharedFolders,
    is AppRoute.LinuxFiles,
    -> AppRoute.LinuxEnvironment

    AppRoute.AppearanceSettings -> AppRoute.AppearanceSettings

    AppRoute.SpeechSettings,
    AppRoute.SpeechRecognition,
    AppRoute.SpeechSynthesis,
    AppRoute.SpeechOss,
    -> AppRoute.SpeechSettings

    AppRoute.DataBackup -> AppRoute.DataBackup
    AppRoute.AssistantOverlaySettings -> AppRoute.AssistantOverlaySettings
    AppRoute.Permissions -> AppRoute.Permissions
    AppRoute.SystemEnhance -> AppRoute.SystemEnhance

    AppRoute.Home,
    is AppRoute.Browser,
    AppRoute.Terminal,
    AppRoute.Workspace,
    AppRoute.Settings,
    -> null
}
