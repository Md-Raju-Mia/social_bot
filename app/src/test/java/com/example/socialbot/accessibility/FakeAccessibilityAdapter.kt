package com.example.socialbot.accessibility

import com.example.socialbot.domain.ScreenType

class FakeAccessibilityAdapter(
    var screen: ScreenType = ScreenType.UNKNOWN,
    var connected: Boolean = true
) : AccessibilityAdapter {
    val intendedActions = mutableListOf<String>()
    private var signature = 1
    override fun isConnected() = connected
    override fun activePackage() = if (connected) AndroidAccessibilityAdapter.INSTAGRAM_PACKAGE else null
    override fun detectScreen() = screen
    override fun setText(selector: NodeSelector, text: CharArray, dryRun: Boolean): Boolean {
        intendedActions += "SET_TEXT(dryRun=$dryRun,length=${text.size})"; return true
    }
    override fun click(selector: NodeSelector, dryRun: Boolean): Boolean {
        intendedActions += "CLICK(dryRun=$dryRun)"; return true
    }
    override fun exists(selector: NodeSelector) =
        selector.texts.none { it == "remind me later" || it == "no, thanks" }
    override fun scrollForward(dryRun: Boolean): Boolean { intendedActions += "SCROLL(dryRun=$dryRun)"; signature++; return true }
    override fun visibleActionHints() = listOf("like")
    override fun isSelected(selector: NodeSelector) = true
    override fun isChecked(selector: NodeSelector) = true
    override fun screenSignature() = signature
}
