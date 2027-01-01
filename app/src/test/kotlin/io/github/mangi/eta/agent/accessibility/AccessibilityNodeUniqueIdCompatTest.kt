package io.github.mangi.eta.agent.accessibility

import android.view.accessibility.AccessibilityNodeInfo
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * AccessibilityNodeInfo.getUniqueId() 是 API 33 专属 API，minSdk 31 下必须走版本守卫，
 * 否则 Android 12 上收集/滚动判定路径会抛 NoSuchMethodError。
 */
@RunWith(RobolectricTestRunner::class)
class AccessibilityNodeUniqueIdCompatTest {

    @Test
    @Config(sdk = [31])
    fun uniqueIdOrEmptyFallbacksToBlankOnApi31() {
        val node = AccessibilityNodeInfo.obtain().apply {
            packageName = "example.app"
            className = "android.widget.Button"
        }
        try {
            // 低版本不允许触碰 getUniqueId：守卫必须回退为空串且不抛异常。
            assertEquals("", node.uniqueIdOrEmpty())
        } finally {
            node.recycle()
        }
    }

    @Test
    @Config(sdk = [34])
    fun uniqueIdOrEmptyReadsUniqueIdOnApi33AndAbove() {
        val node = AccessibilityNodeInfo.obtain().apply {
            packageName = "example.app"
            className = "android.widget.Button"
            uniqueId = "virtual-42"
        }
        try {
            assertEquals("virtual-42", node.uniqueIdOrEmpty())
        } finally {
            node.recycle()
        }
    }
}
