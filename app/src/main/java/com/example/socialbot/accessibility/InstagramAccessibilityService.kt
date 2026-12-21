package com.example.socialbot.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import com.example.socialbot.automation.AutomationController
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class InstagramAccessibilityService : AccessibilityService() {
    @Inject lateinit var adapter: AndroidAccessibilityAdapter
    @Inject lateinit var controller: AutomationController

    override fun onServiceConnected() { super.onServiceConnected(); adapter.attach(this); controller.signalUiChanged() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) { controller.signalUiChanged() }
    override fun onInterrupt() { controller.stop("Accessibility interrupted") }
    override fun onDestroy() { adapter.detach(this); controller.stop("Accessibility disabled"); super.onDestroy() }
}
