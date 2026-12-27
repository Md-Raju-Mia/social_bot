package com.example.socialbot.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import com.example.socialbot.MainActivity
import com.example.socialbot.accessibility.AndroidAccessibilityAdapter.Companion.INSTAGRAM_PACKAGE
import com.example.socialbot.automation.AutomationController
import com.example.socialbot.domain.AutomationState
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@AndroidEntryPoint
class InstagramAccessibilityService : AccessibilityService() {
    @Inject lateinit var adapter: AndroidAccessibilityAdapter
    @Inject lateinit var controller: AutomationController

    private val windowManager by lazy { getSystemService(WindowManager::class.java) }
    private var overlayJob: Job? = null
    private var overlay: LinearLayout? = null
    private var stopButton: Button? = null
    private var overlayTaskId: String? = null
    private var enteredInstagram = false
    private var overlayFinished = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        adapter.attach(this)
        controller.signalUiChanged()
        overlayJob?.cancel()
        overlayJob = CoroutineScope(Dispatchers.Main.immediate).launch {
            while (isActive) {
                updateBotControls()
                delay(350)
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { controller.signalUiChanged() }
    override fun onInterrupt() { controller.stop("Accessibility interrupted") }

    override fun onDestroy() {
        overlayJob?.cancel()
        removeBotControls()
        adapter.detach(this)
        controller.stop("Accessibility disabled")
        super.onDestroy()
    }

    private fun updateBotControls() {
        val status = controller.status.value
        if (status.taskId != overlayTaskId) {
            removeBotControls()
            overlayTaskId = status.taskId
            enteredInstagram = false
            overlayFinished = false
        }
        if (status.taskId == null || overlayFinished) return

        val foreground = adapter.activePackage()
        if (foreground != INSTAGRAM_PACKAGE) {
            if (enteredInstagram && foreground != null) {
                overlayFinished = true
                removeBotControls()
            } else {
                overlay?.visibility = View.INVISIBLE
            }
            return
        }

        enteredInstagram = true
        if (overlay == null) showBotControls()
        overlay?.visibility = View.VISIBLE
        stopButton?.visibility = if (isRunning()) View.VISIBLE else View.GONE
    }

    private fun showBotControls() {
        val toggle = Button(this).apply {
            text = "Bot"
            contentDescription = "Show Social Bot controls"
            minWidth = dp(48)
            minimumWidth = dp(48)
            minimumHeight = dp(48)
            setPadding(dp(8), 0, dp(8), 0)
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(Color.rgb(78, 57, 127))
            }
        }
        val stop = Button(this).apply {
            text = "Stop bot"
            isSingleLine = true
            setOnClickListener {
                if (isRunning()) controller.stop()
                visibility = View.GONE
            }
        }
        val open = Button(this).apply {
            text = "Return to Social Bot"
            isSingleLine = true
            setOnClickListener {
                if (isRunning()) controller.stop("Stopped when returning to Social Bot")
                overlayFinished = true
                removeBotControls()
                startActivity(Intent(this@InstagramAccessibilityService, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            }
        }
        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(6), dp(4), dp(6), dp(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.rgb(248, 245, 252))
            }
            addView(stop, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))
            addView(open, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))
        }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.START
            addView(toggle, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(actions, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) })
        }
        val params = WindowManager.LayoutParams(
            dp(48),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            x = dp(8)
            title = "Social Bot controls"
        }
        toggle.setOnClickListener {
            val expanded = actions.visibility == View.VISIBLE
            actions.visibility = if (expanded) View.GONE else View.VISIBLE
            toggle.contentDescription = if (expanded) "Show Social Bot controls" else "Hide Social Bot controls"
            params.width = dp(if (expanded) 48 else 224)
            if (controls.isAttachedToWindow) windowManager.updateViewLayout(controls, params)
        }
        try {
            windowManager.addView(controls, params)
            overlay = controls
            stopButton = stop
        } catch (_: WindowManager.BadTokenException) {
            overlayFinished = true
        } catch (_: SecurityException) {
            overlayFinished = true
        }
    }

    private fun removeBotControls() {
        val controls = overlay ?: return
        if (controls.isAttachedToWindow) windowManager.removeViewImmediate(controls)
        overlay = null
        stopButton = null
    }

    private fun isRunning() = when (controller.status.value.state) {
        AutomationState.IDLE, AutomationState.COMPLETED, AutomationState.FAILED,
        AutomationState.NEEDS_USER_ACTION, AutomationState.CANCELLED -> false
        else -> true
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()
}
