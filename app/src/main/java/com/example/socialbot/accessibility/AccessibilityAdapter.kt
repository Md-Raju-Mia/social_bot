package com.example.socialbot.accessibility

import android.accessibilityservice.GestureDescription
import android.accessibilityservice.AccessibilityService
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.socialbot.domain.ScreenType
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

data class NodeSelector(
    val viewIds: Set<String> = emptySet(),
    val texts: Set<String> = emptySet(),
    val descriptions: Set<String> = emptySet(),
    val classNames: Set<String> = emptySet(),
    val editable: Boolean? = null,
    val clickable: Boolean? = null,
    val exactText: Boolean = false,
    val exactDescription: Boolean = false,
    val uniqueVisible: Boolean = false,
    val requireUnselected: Boolean = false
)

/** All Instagram-version/localization-sensitive selectors live here. */
object InstagramSelectors {
    val username = NodeSelector(
        viewIds = setOf("com.instagram.android:id/login_username", "com.instagram.android:id/login_username_input"),
        texts = setOf("phone number, username, or email", "username, email or mobile number", "ফোন নম্বর, ইউজারনেম বা ইমেইল"),
        classNames = setOf("android.widget.EditText"), editable = true
    )
    val password = NodeSelector(
        viewIds = setOf("com.instagram.android:id/password", "com.instagram.android:id/login_password_input"),
        texts = setOf("password", "পাসওয়ার্ড"), classNames = setOf("android.widget.EditText"), editable = true
    )
    val loginButton = NodeSelector(
        viewIds = setOf("com.instagram.android:id/button_text", "com.instagram.android:id/log_in_button"),
        texts = setOf("log in", "login", "লগ ইন"), clickable = true
    )
    val otp = NodeSelector(
        texts = setOf("security code", "confirmation code", "enter code", "নিরাপত্তা কোড", "কোড লিখুন"),
        classNames = setOf("android.widget.EditText"), editable = true
    )
    val continueButton = NodeSelector(
        texts = setOf("continue", "confirm", "next", "চালিয়ে যান", "নিশ্চিত করুন"), clickable = true
    )
    val searchTab = NodeSelector(
        viewIds = setOf("com.instagram.android:id/search_tab", "com.instagram.android:id/search_tab_button"),
        descriptions = setOf("search and explore", "search", "অনুসন্ধান", "সার্চ"), clickable = true
    )
    val searchInput = NodeSelector(
        viewIds = setOf("com.instagram.android:id/action_bar_search_edit_text", "com.instagram.android:id/search_edit_text"),
        texts = setOf("search", "অনুসন্ধান", "সার্চ"),
        classNames = setOf("android.widget.EditText"), editable = true
    )
    fun exactUsername(username: String) = NodeSelector(texts = setOf(username.lowercase()), exactText = true)
    val profileAction = NodeSelector(
        texts = setOf("follow", "following", "message", "edit profile", "ফলো", "মেসেজ", "প্রোফাইল এডিট করুন"),
        clickable = true
    )
    val like = NodeSelector(
        descriptions = setOf("like", "like button", "লাইক", "লাইক বাটন"),
        clickable = true, exactDescription = true, requireUnselected = true
    )
    val unlike = NodeSelector(
        descriptions = setOf("unlike", "unlike button", "remove like", "লাইক সরান", "লাইক সরানোর বাটন"),
        clickable = true, exactDescription = true
    )
    val homeTab = NodeSelector(descriptions = setOf("home", "হোম"), clickable = true, exactDescription = true)
    val homeSignals = setOf("home", "search and explore", "new post", "reels", "profile", "হোম", "রিলস", "প্রোফাইল")
    val otpSignals = setOf("enter security code", "confirmation code", "two-factor authentication", "কোড লিখুন", "নিরাপত্তা কোড")
    val securitySignals = setOf("captcha", "suspicious login", "approve login", "confirm it's you", "biometric", "choose an account", "challenge required")
}

interface AccessibilityAdapter {
    fun isConnected(): Boolean
    fun activePackage(): String?
    fun detectScreen(): ScreenType
    fun setText(selector: NodeSelector, text: CharArray, dryRun: Boolean): Boolean
    fun click(selector: NodeSelector, dryRun: Boolean): Boolean
    fun exists(selector: NodeSelector): Boolean
    fun scrollForward(dryRun: Boolean): Boolean
    fun refreshFeed(): Boolean = false
    suspend fun tapPhotoEditorNext(): Boolean = false
    fun dismissInstagramKeyboard(): Boolean = false
    fun visibleActionHints(): List<String>
    fun isSelected(selector: NodeSelector): Boolean
    fun isChecked(selector: NodeSelector): Boolean
    fun screenSignature(): Int
}

class AndroidAccessibilityAdapter : AccessibilityAdapter {
    @Volatile private var service: InstagramAccessibilityService? = null
    fun attach(value: InstagramAccessibilityService) { service = value }
    fun detach(value: InstagramAccessibilityService) { if (service === value) service = null }
    override fun isConnected() = service != null
    override fun activePackage() = service?.rootInActiveWindow?.packageName?.toString()

    override fun detectScreen(): ScreenType {
        val root = service?.rootInActiveWindow ?: return ScreenType.UNKNOWN
        if (root.packageName?.toString() != INSTAGRAM_PACKAGE) return ScreenType.UNKNOWN
        val nodes = flatten(root)
        val corpus = nodes.flatMap { listOfNotNull(it.text?.toString(), it.contentDescription?.toString()) }
            .joinToString(" ").lowercase()
        if (InstagramSelectors.securitySignals.any(corpus::contains)) return ScreenType.SECURITY_CHECK
        val hasOtpEdit = nodes.any { matches(it, InstagramSelectors.otp) }
        if (hasOtpEdit || InstagramSelectors.otpSignals.any(corpus::contains)) return ScreenType.OTP
        val hasPassword = nodes.any { matches(it, InstagramSelectors.password) }
        val hasLogin = nodes.any { matches(it, InstagramSelectors.loginButton) }
        if (hasPassword && hasLogin) return ScreenType.LOGIN
        val homeScore = InstagramSelectors.homeSignals.count(corpus::contains)
        return if (homeScore >= 2) ScreenType.HOME else ScreenType.UNKNOWN
    }

    override fun setText(selector: NodeSelector, text: CharArray, dryRun: Boolean): Boolean {
        val node = find(selector) ?: return false
        if (dryRun) return true
        val value = text.concatToString()
        return try {
            node.performAction(AccessibilityNodeInfo.ACTION_FOCUS) &&
                node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
                })
        } finally { /* String lifetime is bounded to this call; never logged or persisted. */ }
    }

    override fun click(selector: NodeSelector, dryRun: Boolean): Boolean {
        var node = find(selector) ?: return false
        if (selector.requireUnselected && (!node.refresh() || !matches(node, selector))) return false
        while (!node.isClickable && node.parent != null) node = node.parent
        if (selector.requireUnselected && (node.isSelected || node.isChecked || !node.isVisibleToUser)) return false
        if (selector.uniqueVisible && (!node.isClickable || !node.isVisibleToUser)) return false
        return dryRun || (node.isEnabled && node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }

    override fun exists(selector: NodeSelector): Boolean = find(selector) != null

    override fun scrollForward(dryRun: Boolean): Boolean = swipeFeed(dryRun, 0.84f, 0.20f)

    override fun refreshFeed(): Boolean = swipeFeed(false, 0.28f, 0.82f)

    override fun dismissInstagramKeyboard(): Boolean {
        val currentService = service ?: return false
        if (activePackage() != INSTAGRAM_PACKAGE ||
            currentService.windows.none { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }) return false
        return currentService.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
    }

    override suspend fun tapPhotoEditorNext(): Boolean {
        val currentService = service ?: return false
        val root = currentService.rootInActiveWindow ?: return false
        if (root.packageName?.toString() != INSTAGRAM_PACKAGE) return false
        val bounds = Rect().also(root::getBoundsInScreen)
        if (bounds.width() <= 0 || bounds.height() < bounds.width() * 1.5f) return false
        // Anchor to the editor toolbar so system bars and window insets do not shift the tap.
        val ratio = find(NodeSelector(
            texts = setOf("ratio", "অনুপাত"), exactText = true, uniqueVisible = true
        )) ?: return false
        val toolbarLabel = Rect().also(ratio::getBoundsInScreen)
        if (toolbarLabel.isEmpty ||
            toolbarLabel.centerX() < bounds.left + bounds.width() * 0.75f ||
            toolbarLabel.centerY() < bounds.top + bounds.height() * 0.65f) return false
        val x = toolbarLabel.exactCenterX() - bounds.width() * 0.025f
        val y = toolbarLabel.exactCenterY() + bounds.width() * 0.163f
        if (!bounds.contains(x.toInt(), y.toInt())) return false
        val path = Path().apply {
            moveTo(x, y)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        return withTimeoutOrNull(1_500) {
            suspendCancellableCoroutine { continuation ->
                val callback = object : android.accessibilityservice.AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription) {
                        if (continuation.isActive) continuation.resume(true)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription) {
                        if (continuation.isActive) continuation.resume(false)
                    }
                }
                if (!currentService.dispatchGesture(gesture, callback, null)) continuation.resume(false)
            }
        } ?: false
    }

    private fun swipeFeed(dryRun: Boolean, from: Float, to: Float): Boolean {
        val root = service?.rootInActiveWindow ?: return false
        if (dryRun) return true
        val bounds = Rect().also(root::getBoundsInScreen)
        if (bounds.width() <= 0 || bounds.height() <= 0) return false
        val x = bounds.left + bounds.width() * 0.62f
        val path = Path().apply {
            moveTo(x, bounds.top + bounds.height() * from)
            lineTo(x, bounds.top + bounds.height() * to)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 700))
            .build()
        return service?.dispatchGesture(gesture, null, null) == true
    }

    override fun visibleActionHints(): List<String> {
        val root = service?.rootInActiveWindow ?: return emptyList()
        val keys = setOf("like", "heart", "comment", "share", "লাইক", "কমেন্ট", "শেয়ার")
        val idKeys = setOf("_like", "like_", "_comment", "comment_", "_share", "share_")
        return flatten(root).mapNotNull { node ->
            val description = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
            val id = node.viewIdResourceName.orEmpty().substringAfterLast('/')
            when {
                description.isNotEmpty() && keys.any(description::contains) -> description.take(60)
                id.isNotEmpty() && idKeys.any(id.lowercase()::contains) -> id.take(60)
                else -> null
            }
        }.distinct().take(8)
    }

    override fun isSelected(selector: NodeSelector): Boolean = find(selector)?.isSelected == true
    override fun isChecked(selector: NodeSelector): Boolean = find(selector)?.isChecked == true

    override fun screenSignature(): Int {
        val root = service?.rootInActiveWindow ?: return 0
        return flatten(root).fold(1) { hash, node ->
            31 * hash + listOf(node.viewIdResourceName, node.text?.toString(), node.contentDescription?.toString()).hashCode()
        }
    }

    private fun find(selector: NodeSelector): AccessibilityNodeInfo? {
        val root = service?.rootInActiveWindow ?: return null
        val nodes = flatten(root)
        if (!selector.uniqueVisible) return nodes.firstOrNull { matches(it, selector) }
        if (root.packageName?.toString() != INSTAGRAM_PACKAGE) return null
        return nodes.singleOrNull { it.isVisibleToUser && matches(it, selector) }
    }

    private fun flatten(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>()
        val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        while (queue.isNotEmpty() && result.size < 1000) {
            val node = queue.removeFirst(); result += node
            repeat(node.childCount) { index -> node.getChild(index)?.let(queue::addLast) }
        }
        return result
    }

    private fun matches(node: AccessibilityNodeInfo, selector: NodeSelector): Boolean {
        val id = node.viewIdResourceName.orEmpty()
        val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
        val hint = if (selector.uniqueVisible && android.os.Build.VERSION.SDK_INT >= 26) {
            node.hintText?.toString()?.trim()?.lowercase().orEmpty()
        } else ""
        val description = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
        val className = node.className?.toString().orEmpty()
        val identityMatch =
            (selector.viewIds.isNotEmpty() && id in selector.viewIds) ||
            (selector.texts.isNotEmpty() && selector.texts.any { if (selector.exactText) text == it || hint == it else text.contains(it) }) ||
            (selector.descriptions.isNotEmpty() && selector.descriptions.any { if (selector.exactDescription) description == it else description == it || description.contains(it) })
        val structuralMatch = selector.classNames.isEmpty() || className in selector.classNames
        return identityMatch && structuralMatch &&
            (!selector.requireUnselected || (node.isVisibleToUser && !node.isSelected && !node.isChecked)) &&
            (selector.editable == null || node.isEditable == selector.editable) &&
            (selector.clickable == null || node.isClickable == selector.clickable || node.parent?.isClickable == selector.clickable)
    }

    companion object { const val INSTAGRAM_PACKAGE = "com.instagram.android" }
}
