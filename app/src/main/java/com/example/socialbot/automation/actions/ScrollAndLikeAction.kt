package com.example.socialbot.automation.actions

import com.example.socialbot.accessibility.AccessibilityAdapter
import com.example.socialbot.accessibility.AndroidAccessibilityAdapter.Companion.INSTAGRAM_PACKAGE
import com.example.socialbot.accessibility.InstagramSelectors
import kotlinx.coroutines.delay
import javax.inject.Inject

data class BatchLikeResult(val postsSeen: Int, val likes: Int, val message: String)

class ScrollAndLikeAction @Inject constructor(private val adapter: AccessibilityAdapter) {
    suspend fun execute(maxPosts: Int, maxLikes: Int, delayMs: Long, dryRun: Boolean): ActionResult {
        val postsLimit = maxPosts.coerceIn(1, 20)
        val likesLimit = maxLikes.coerceIn(0, postsLimit)
        val safeDelay = delayMs.coerceIn(1_500, 15_000)
        var likes = 0
        var seen = 0
        if (adapter.activePackage() != INSTAGRAM_PACKAGE) return ActionResult.NeedsUser("Instagram left foreground")
        if (!adapter.exists(InstagramSelectors.homeTab)) return ActionResult.NeedsUser("Instagram Home tab was not found")
        if (!dryRun) {
            if (!adapter.click(InstagramSelectors.homeTab, false)) return ActionResult.NeedsUser("Instagram Home could not be opened")
            delay(700)
        }
        if (dryRun) {
            val found = adapter.exists(InstagramSelectors.like)
            val hints = adapter.visibleActionHints().joinToString().ifBlank { "none" }
            return ActionResult.Success("Dry-run: current screen Like=${if (found) "found" else "not found"}; action hints: $hints")
        }
        repeat(postsLimit) {
            if (adapter.activePackage() != INSTAGRAM_PACKAGE) return ActionResult.NeedsUser("Instagram left foreground")
            seen++
            if (adapter.exists(InstagramSelectors.like) && likes < likesLimit) {
                if (!adapter.click(InstagramSelectors.like, dryRun)) return ActionResult.NeedsUser("Like control could not be activated")
                if (!dryRun) {
                    delay(500)
                    if (!adapter.exists(InstagramSelectors.unlike)) return ActionResult.NeedsUser("Like result could not be verified")
                }
                likes++
            }
            if (it < postsLimit - 1) {
                if (!dryRun) delay(safeDelay)
                if (!adapter.scrollForward(dryRun)) return ActionResult.NeedsUser("Feed could not be scrolled safely")
                if (!dryRun) delay(700)
            }
        }
        val prefix = if (dryRun) "Dry-run" else "Completed"
        return ActionResult.Success("$prefix: checked $seen posts, ${if (dryRun) "would like" else "liked"} $likes")
    }
}
