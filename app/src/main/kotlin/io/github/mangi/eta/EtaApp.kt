package io.github.mangi.eta

import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.ComposeFoundationFlags
import androidx.compose.foundation.ExperimentalFoundationApi
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import io.github.mangi.eta.agent.browser.BrowserSessionRegistry
import io.github.mangi.eta.agent.mcp.server.McpServerHostSettingsRepository
import io.github.mangi.eta.config.Prefs
import io.github.mangi.eta.core.AppStrings
import java.util.concurrent.CopyOnWriteArraySet

/**
 * 模块 UI 进程的 Application。
 *
 * 在进程启动时注册 [XposedServiceHelper] 监听器，框架会通过 XposedProvider 推送 binder，
 * 随后 UI 即可拿到 [XposedService] 写入 RemotePreferences，跨进程同步到各 hook 进程。
 */
class EtaApp : Application(), XposedServiceHelper.OnServiceListener {

    /** 仅主进程创建；`:voice` / `:recognition` 等辅助进程保持为 null。 */
    internal var container: AppContainer? = null
        private set

    interface ServiceStateListener {
        fun onServiceStateChanged(service: XposedService?)
    }

    override fun onCreate() {
        super.onCreate()
        configureComposeTextSelection()
        AppStrings.init(this)
        Prefs.initLocal(this)
        if (!AppProcessPolicy.shouldInitializeFullRuntime(Application.getProcessName(), packageName)) {
            return
        }
        container = AppContainer(this).also(AppContainer::initialize)
        McpServerHostSettingsRepository.init(this)
        XposedServiceHelper.registerListener(this)
    }

    /**
     * 文本选择统一回退到经典系统浮动工具条。
     *
     * 本仓库随 miuix 间接依赖 Compose Foundation 1.13，该版本的文本选择默认走
     * “新上下文菜单（ToolbarRequester）+ 智能选择（TextClassifier）”路径。在 HyperOS /
     * ColorOS 等 ROM 上实测，静态文本（SelectionContainer）长按取词依赖 OEM 分类器，
     * 分类结果可能把选区坍缩，浮动条只剩“全选”且点击无响应；输入框与输出走同一开关，
     * 必须一起回退才能保证行为一致。
     *
     * 经典路径是进程内的 FloatingActionMode（复制/全选等回调直接命中本进程代码），
     * 加上基于排版结果的取词，不经过分类器，在各 ROM 上长期稳定。必须在 Compose
     * 装载前（Application onCreate 最前面）设置，官方文档明确不允许运行中切换。
     */
    @OptIn(ExperimentalFoundationApi::class)
    private fun configureComposeTextSelection() {
        ComposeFoundationFlags.isNewContextMenuEnabled = false
        ComposeFoundationFlags.isSmartSelectionEnabled = false
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
            BrowserSessionRegistry.releaseIdlePages()
        }
    }

    override fun onServiceBind(service: XposedService) {
        serviceInstance = service
        Prefs.reconcileAgentPreferences(service)
        dispatch(service)
    }

    override fun onServiceDied(service: XposedService) {
        // 只有当前持有的 service 死亡时才清空并派发 null；
        // 多 framework 场景下死掉的可能是已被替换的旧实例，无需影响 UI。
        if (serviceInstance === service) {
            serviceInstance = null
            dispatch(null)
        }
    }

    companion object {
        @Volatile
        var serviceInstance: XposedService? = null
            private set

        private val listeners = CopyOnWriteArraySet<ServiceStateListener>()
        private val mainHandler = Handler(Looper.getMainLooper())

        fun addServiceStateListener(listener: ServiceStateListener, notifyImmediately: Boolean) {
            listeners.add(listener)
            if (notifyImmediately) {
                dispatchTo(listener, serviceInstance)
            }
        }

        fun removeServiceStateListener(listener: ServiceStateListener) {
            listeners.remove(listener)
        }

        private fun dispatch(service: XposedService?) {
            listeners.forEach { dispatchTo(it, service) }
        }

        private fun dispatchTo(listener: ServiceStateListener, service: XposedService?) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                listener.onServiceStateChanged(service)
            } else {
                mainHandler.post {
                    if (listeners.contains(listener)) {
                        listener.onServiceStateChanged(service)
                    }
                }
            }
        }
    }
}
