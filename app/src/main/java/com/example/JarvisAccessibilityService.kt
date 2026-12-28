package com.example

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class JarvisAccessibilityService : AccessibilityService() {
    companion object { var instance: JarvisAccessibilityService? = null }

    override fun onServiceConnected() { instance = this }
    override fun onDestroy() { instance = null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun lock() = performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)

    private fun nodes(n: AccessibilityNodeInfo?): Sequence<AccessibilityNodeInfo> = sequence {
        if (n == null) return@sequence
        yield(n)
        for (i in 0 until n.childCount) yieldAll(nodes(n.getChild(i)))
    }

    fun readScreen(): String = nodes(rootInActiveWindow)
        .filter { it.isVisibleToUser && !it.isPassword }
        .mapNotNull { (it.text ?: it.contentDescription)?.toString() }
        .filter { it.isNotBlank() }
        .distinct().joinToString(". ").take(1500)

    fun tap(label: String): Boolean {
        var n = nodes(rootInActiveWindow).firstOrNull {
            it.isVisibleToUser &&
            (it.text ?: it.contentDescription)?.toString()?.contains(label, true) == true
        }
        while (n != null && !n.isClickable) n = n.parent
        return n?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    fun scroll(down: Boolean): Boolean {
        val action = if (down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                     else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        return nodes(rootInActiveWindow).firstOrNull { it.isScrollable }
            ?.performAction(action) == true
    }

    fun type(text: String): Boolean {
        val field = findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }
}
