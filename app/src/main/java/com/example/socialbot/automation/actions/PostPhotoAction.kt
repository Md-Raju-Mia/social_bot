package com.example.socialbot.automation.actions

import com.example.socialbot.accessibility.AccessibilityAdapter
import com.example.socialbot.accessibility.AndroidAccessibilityAdapter.Companion.INSTAGRAM_PACKAGE
import com.example.socialbot.accessibility.NodeSelector
import com.example.socialbot.accessibility.InstagramSelectors
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

class PostPhotoAction @Inject constructor(private val adapter: AccessibilityAdapter) {
    suspend fun execute(caption: String, postReference: String? = null, onSharing: () -> Unit): ActionResult {
        val captionValue = NodeSelector(
            texts = setOf(caption.lowercase()), exactText = true, uniqueVisible = true
        )
        fun isComposer() = adapter.exists(newPost) &&
            (adapter.exists(captionField.copy(editable = null)) || adapter.exists(captionValue) ||
                (adapter.exists(tagPeople) && adapter.exists(addLocation)))
        val composerOpened = await(12_000) { isComposer() || isPhotoEditor() }
        if (!composerOpened) return ActionResult.NeedsUser("Instagram’s photo editor didn’t open. Check login or verification.")

        if (!isComposer()) {
            currentCoroutineContext().ensureActive()
            val clicked = isPhotoEditor() && adapter.click(next, false)
            if (!clicked || !await(1_500, ::isComposer)) {
                currentCoroutineContext().ensureActive()
                if (!isComposer() && isPhotoEditor() && !adapter.tapPhotoEditorNext()) {
                    return ActionResult.NeedsUser("Instagram’s editor stayed open. The toolbar-based Next tap could not be completed.")
                }
                if (!await(8_000, ::isComposer)) {
                    val detail = if (isPhotoEditor()) "The editor stayed open after Next."
                    else "The caption screen could not be recognized."
                    return ActionResult.NeedsUser("Instagram’s New post screen could not be opened. $detail")
                }
            }
        }

        val captionControl = captionField.copy(texts = captionField.texts + caption.lowercase())
        if (!adapter.exists(captionValue)) {
            if (!adapter.exists(captionControl)) {
                currentCoroutineContext().ensureActive()
                if (!adapter.click(captionField.copy(editable = null), false) ||
                    !await(4_000) { adapter.exists(captionControl) }) {
                    return ActionResult.NeedsUser("Instagram’s caption field could not be opened.")
                }
            }
            currentCoroutineContext().ensureActive()
            if (!adapter.setText(captionControl, caption.toCharArray(), false)) {
                return ActionResult.NeedsUser("Instagram’s caption could not be filled.")
            }
        }
        if (!await(5_000) { isComposer() && adapter.exists(captionValue) }) {
            return ActionResult.NeedsUser("Could not verify the caption. Review the draft in Instagram.")
        }
        currentCoroutineContext().ensureActive()
        if (isComposer() && adapter.exists(captionValue)) {
            adapter.dismissInstagramKeyboard()
        }
        fun findShare() = shareSelectors.firstOrNull(adapter::exists)
        if (!await(5_000) { isComposer() && adapter.exists(captionValue) && findShare() != null }) {
            return ActionResult.NeedsUser("Caption verified, but the Share button did not become available.")
        }

        currentCoroutineContext().ensureActive()
        val shareControl = findShare()
        onSharing()
        if (!isComposer() || !adapter.exists(captionValue) || shareControl == null || !adapter.click(shareControl, false)) {
            return ActionResult.NeedsUser("Share could not be confirmed. Check Instagram before trying again.")
        }
        val feedReference = postReference?.lowercase()?.let {
            NodeSelector(texts = setOf(it), descriptions = setOf(it), editable = false, uniqueVisible = true)
        }
        var checkedBelowPhoto = false
        fun publishedInInstagram(): Boolean {
            if (isComposer()) return false
            if (adapter.exists(posted)) return true
            if (feedReference == null || !adapter.exists(InstagramSelectors.homeTab)) return false
            if (adapter.exists(feedReference.copy(descriptions = emptySet())) ||
                adapter.exists(feedReference.copy(texts = emptySet()))) return true
            if (!checkedBelowPhoto && adapter.exists(viewInsights)) {
                checkedBelowPhoto = true
                adapter.scrollForward(false)
            }
            return false
        }
        var confirmed = false
        val resultAppeared = await(25_000) {
            confirmed = !adapter.exists(facebookPrompt) && publishedInInstagram()
            confirmed || adapter.exists(facebookPrompt)
        }
        val published = when {
            !resultAppeared -> false
            confirmed -> true
            else -> {
                currentCoroutineContext().ensureActive()
                if (adapter.exists(facebookPrompt) && !adapter.click(skipFacebook, false)) {
                    return ActionResult.NeedsUser("Instagram asked to share to Facebook too. Choose Not now, then check your Instagram feed.")
                }
                await(25_000) {
                    !adapter.exists(facebookPrompt) && publishedInInstagram()
                }
            }
        }
        return if (published) ActionResult.Success("Photo published to Instagram Feed.")
        else ActionResult.NeedsUser("Share was tapped, but Instagram didn’t confirm publication. Check your feed before retrying.")
    }

    private fun isPhotoEditor(): Boolean {
        if (adapter.activePackage() != INSTAGRAM_PACKAGE) return false
        return editorTools.count { tool ->
            adapter.exists(tool.copy(descriptions = emptySet())) ||
                adapter.exists(tool.copy(texts = emptySet()))
        } >= 2
    }

    private suspend fun await(timeoutMs: Long, condition: () -> Boolean): Boolean {
        var instagramOpened = false
        return withTimeoutOrNull(timeoutMs) {
            while (true) {
                val foreground = adapter.activePackage()
                if (foreground == INSTAGRAM_PACKAGE) {
                    instagramOpened = true
                    if (condition()) return@withTimeoutOrNull true
                } else if (instagramOpened && foreground != null) {
                    return@withTimeoutOrNull false
                }
                delay(150)
            }
            @Suppress("UNREACHABLE_CODE")
            false
        } ?: false
    }

    private companion object {
        fun label(vararg names: String, clickable: Boolean? = null) = NodeSelector(
            texts = names.toSet(), descriptions = names.toSet(), clickable = clickable,
            exactText = true, exactDescription = true, uniqueVisible = true
        )

        val next = label("next", "পরবর্তী", clickable = true)
        val editorTools = listOf(label("filter", "ফিল্টার"), label("overlay", "ওভারলে"), label("ratio", "অনুপাত"))
        val newPost = label("new post", "নতুন পোস্ট")
        val tagPeople = label("tag people", "মানুষকে ট্যাগ করুন")
        val addLocation = label("add location", "লোকেশন যোগ করুন")
        val captionField = label("write a caption", "write a caption...", "add a caption", "ক্যাপশন লিখুন").copy(
            viewIds = setOf("com.instagram.android:id/caption_text_view", "com.instagram.android:id/caption_input_text"),
            editable = true
        )
        val share = label("share", "শেয়ার")
        val shareSelectors = listOf(
            share.copy(texts = emptySet(), descriptions = emptySet(), viewIds = setOf(
                "com.instagram.android:id/share_button",
                "com.instagram.android:id/creation_share_button"
            )),
            share.copy(descriptions = emptySet()),
            share.copy(texts = emptySet())
        )
        val posted = label("post shared", "your post was shared", "your post has been shared", "পোস্ট শেয়ার করা হয়েছে")
        val viewInsights = label("view insights", "ইনসাইট দেখুন").copy(descriptions = emptySet())
        val facebookPrompt = label("share your posts to facebook too")
        val skipFacebook = label("not now", "এখন নয়").copy(descriptions = emptySet())
    }
}
