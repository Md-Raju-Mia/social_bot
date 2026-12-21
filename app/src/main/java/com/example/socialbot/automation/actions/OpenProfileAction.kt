package com.example.socialbot.automation.actions

import com.example.socialbot.accessibility.AccessibilityAdapter
import com.example.socialbot.accessibility.AndroidAccessibilityAdapter.Companion.INSTAGRAM_PACKAGE
import com.example.socialbot.accessibility.InstagramSelectors
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

sealed interface ActionResult {
    data class Success(val message: String) : ActionResult
    data class NeedsUser(val message: String) : ActionResult
}

/** Navigates through visible Accessibility nodes only; it never uses coordinates. */
class OpenProfileAction @Inject constructor(private val adapter: AccessibilityAdapter) {
    suspend fun execute(username: String, dryRun: Boolean): ActionResult {
        val normalized = username.trim().removePrefix("@").lowercase()
        if (!normalized.matches(Regex("[a-z0-9._]{1,30}"))) {
            return ActionResult.NeedsUser("Target username format is invalid")
        }
        if (!adapter.exists(InstagramSelectors.searchTab)) {
            return ActionResult.NeedsUser("Instagram Search tab was not found confidently")
        }
        if (dryRun) return ActionResult.Success("Dry-run found Search; no navigation or typing performed")
        if (!adapter.click(InstagramSelectors.searchTab, dryRun = false)) {
            return ActionResult.NeedsUser("Could not open Instagram Search")
        }
        if (!await(5_000) { adapter.exists(InstagramSelectors.searchInput) }) {
            return ActionResult.NeedsUser("Search input did not appear")
        }
        val chars = normalized.toCharArray()
        try {
            if (!adapter.setText(InstagramSelectors.searchInput, chars, dryRun = false)) {
                return ActionResult.NeedsUser("Could not enter the target username")
            }
        } finally { chars.fill('\u0000') }
        val exactResult = InstagramSelectors.exactUsername(normalized)
        if (!await(7_000) { adapter.exists(exactResult) }) {
            return ActionResult.NeedsUser("No exact username result was found")
        }
        if (!adapter.click(exactResult, dryRun = false)) {
            return ActionResult.NeedsUser("Exact username result could not be opened")
        }
        delay(500)
        return if (await(7_000) { adapter.exists(exactResult) && adapter.exists(InstagramSelectors.profileAction) }) {
            ActionResult.Success("Opened profile @$normalized")
        } else ActionResult.NeedsUser("Profile opening could not be verified")
    }

    private suspend fun await(timeoutMs: Long, predicate: () -> Boolean): Boolean =
        withTimeoutOrNull(timeoutMs) {
            while (adapter.activePackage() == INSTAGRAM_PACKAGE) {
                if (predicate()) return@withTimeoutOrNull true
                delay(250)
            }
            false
        } ?: false
}
