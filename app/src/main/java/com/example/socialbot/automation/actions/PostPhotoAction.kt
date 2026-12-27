package com.example.socialbot.automation.actions

import com.example.socialbot.accessibility.AccessibilityAdapter
import com.example.socialbot.accessibility.AndroidAccessibilityAdapter.Companion.INSTAGRAM_PACKAGE
import com.example.socialbot.accessibility.NodeSelector
import javax.inject.Inject
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

class PostPhotoAction @Inject constructor(private val adapter: AccessibilityAdapter) {
    suspend fun execute(caption: String, onSharing: () -> Unit): ActionResult {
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
            if (!isPhotoEditor() ||
                !(adapter.click(next, false) || (isPhotoEditor() && adapter.tapPhotoEditorNext())) ||
                !await(8_000, ::isComposer)) {
                return ActionResult.NeedsUser("Instagram’s New post screen could not be opened.")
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
        if (!await(5_000) { isComposer() && adapter.exists(captionValue) && adapter.exists(share) }) {
            return ActionResult.NeedsUser("Could not verify the caption and Share button. Review the draft in Instagram.")
        }

        currentCoroutineContext().ensureActive()
        onSharing()
        if (!isComposer() || !adapter.exists(captionValue) || !adapter.click(share, false)) {
            return ActionResult.NeedsUser("Share could not be confirmed. Check Instagram before trying again.")
        }
        val published = await(25_000) { !isComposer() && adapter.exists(posted) }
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
        val share = label("share", "শেয়ার", clickable = true)
        val posted = label("post shared", "your post was shared", "your post has been shared", "পোস্ট শেয়ার করা হয়েছে")
    }
}
