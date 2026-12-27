package com.example.socialbot.automation.actions

import com.example.socialbot.accessibility.AccessibilityAdapter
import com.example.socialbot.accessibility.AndroidAccessibilityAdapter.Companion.INSTAGRAM_PACKAGE
import com.example.socialbot.accessibility.InstagramSelectors
import com.example.socialbot.accessibility.NodeSelector
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

data class BatchLikeResult(val postsSeen: Int, val likes: Int, val message: String)

class ScrollAndLikeAction @Inject constructor(private val adapter: AccessibilityAdapter) {
    suspend fun execute(
        maxPosts: Int, maxLikes: Int, delayMs: Long, dryRun: Boolean, scanFullBatch: Boolean = false
    ): ActionResult {
        val postsLimit = maxPosts.coerceIn(1, 20)
        val likesLimit = maxLikes.coerceIn(0, postsLimit)
        val safeDelay = delayMs.coerceIn(1_500, 15_000)
        var likes = 0
        var seen = 0
        if (adapter.activePackage() != INSTAGRAM_PACKAGE) return ActionResult.NeedsUser("Instagram left foreground")
        if (!dismissRatingPrompt()) return ActionResult.NeedsUser("Dismiss Instagram’s rating prompt to continue.")
        if (!adapter.exists(InstagramSelectors.homeTab)) return ActionResult.NeedsUser("Instagram Home tab was not found")
        if (!adapter.isSelected(InstagramSelectors.homeTab)) {
            if (!adapter.click(InstagramSelectors.homeTab, false)) return ActionResult.NeedsUser("Instagram Home could not be opened")
            delay(700)
        }
        for (index in 0 until postsLimit) {
            if (adapter.activePackage() != INSTAGRAM_PACKAGE) return ActionResult.NeedsUser("Instagram left foreground")
            if (!dismissRatingPrompt()) return ActionResult.NeedsUser("Dismiss Instagram’s rating prompt to continue.")
            seen++
            if (likes < likesLimit && adapter.exists(InstagramSelectors.like) &&
                (dryRun || adapter.click(InstagramSelectors.like, false))) {
                likes++
            }
            if (!scanFullBatch && likesLimit > 0 && likes >= likesLimit) break
            if (index < postsLimit - 1) {
                if (!dryRun) delay(safeDelay)
                if (!dismissRatingPrompt()) return ActionResult.NeedsUser("Dismiss Instagram’s rating prompt to continue.")
                var changed = scrollAndWait()
                if (ratingPromptVisible()) {
                    if (!dismissRatingPrompt()) return ActionResult.NeedsUser("Dismiss Instagram’s rating prompt to continue.")
                    changed = scrollAndWait()
                }
                if (!changed) return ActionResult.NeedsUser("Feed did not move after swipe")
                delay(500)
            }
        }
        val prefix = if (dryRun) "Preview" else "Completed"
        val hints = if (likes == 0) "; hints: ${adapter.visibleActionHints().joinToString().ifBlank { "none" }}" else ""
        return ActionResult.Success("$prefix: checked $seen posts, ${if (dryRun) "would like" else "sent likes to"} $likes$hints")
    }

    private suspend fun scrollAndWait(): Boolean {
        if (adapter.activePackage() != INSTAGRAM_PACKAGE) return false
        val before = adapter.screenSignature()
        if (!adapter.scrollForward(false)) return false
        return withTimeoutOrNull(2_500) {
            while (adapter.activePackage() == INSTAGRAM_PACKAGE && !ratingPromptVisible()) {
                if (adapter.screenSignature() != before) return@withTimeoutOrNull true
                delay(150)
            }
            false
        } ?: false
    }

    private fun ratingPromptVisible() =
        adapter.activePackage() == INSTAGRAM_PACKAGE && adapter.exists(rateLater) && adapter.exists(rateDecline)

    private suspend fun dismissRatingPrompt(): Boolean {
        if (!ratingPromptVisible()) return true
        if (!adapter.click(rateLater, false)) return false
        return withTimeoutOrNull(2_000) {
            while (ratingPromptVisible()) delay(100)
            adapter.activePackage() == INSTAGRAM_PACKAGE
        } ?: false
    }

    private companion object {
        val rateLater = NodeSelector(texts = setOf("remind me later"), exactText = true, uniqueVisible = true)
        val rateDecline = NodeSelector(texts = setOf("no, thanks"), exactText = true, uniqueVisible = true)
    }
}
