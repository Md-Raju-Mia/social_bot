package com.example.socialbot.automation.actions

import com.example.socialbot.accessibility.AccessibilityAdapter
import com.example.socialbot.accessibility.AndroidAccessibilityAdapter.Companion.INSTAGRAM_PACKAGE
import com.example.socialbot.accessibility.FakeAccessibilityAdapter
import com.example.socialbot.accessibility.NodeSelector
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PostPhotoActionTest {
    @Test fun `opens composer fills caption and shares once`() = runBlocking {
        val adapter = PostAdapter(confirmPublication = true)
        val result = PostPhotoAction(adapter).execute("Test caption") {}

        assertTrue(result is ActionResult.Success)
        assertEquals(listOf("next", "Test caption", "share"), adapter.actions)
    }

    @Test fun `leaving Instagram after Share does not trigger a retry or success`() = runBlocking {
        val adapter = PostAdapter(confirmPublication = false)
        val result = PostPhotoAction(adapter).execute("Test caption") {}

        assertTrue(result is ActionResult.NeedsUser)
        assertEquals(listOf("next", "Test caption", "share"), adapter.actions)
    }

    @Test fun `recognized editor can advance when Next is absent from the accessibility tree`() = runBlocking {
        val adapter = PostAdapter(confirmPublication = true, exposesNext = false)
        val result = PostPhotoAction(adapter).execute("Test caption") {}

        assertTrue(result is ActionResult.Success)
        assertEquals(listOf("tap next", "Test caption", "share"), adapter.actions)
    }

    @Test fun `falls back when Instagram accepts Next without changing screens`() = runBlocking {
        val adapter = PostAdapter(confirmPublication = true, advancesOnClick = false)
        val result = PostPhotoAction(adapter).execute("Test caption") {}

        assertTrue(result is ActionResult.Success)
        assertEquals(listOf("next", "tap next", "Test caption", "share"), adapter.actions)
    }

    @Test fun `closes the caption keyboard before tapping Share`() = runBlocking {
        val adapter = PostAdapter(confirmPublication = true, keyboardAfterCaption = true)
        val result = PostPhotoAction(adapter).execute("Test caption") {}

        assertTrue(result is ActionResult.Success)
        assertEquals(listOf("next", "Test caption", "dismiss keyboard", "share"), adapter.actions)
    }

    @Test fun `skips Facebook sharing and confirms the Instagram post`() = runBlocking {
        val adapter = PostAdapter(confirmPublication = true, offersFacebookSharing = true)
        val result = PostPhotoAction(adapter).execute("Test caption") {}

        assertTrue(result is ActionResult.Success)
        assertEquals(listOf("next", "Test caption", "share", "not now"), adapter.actions)
    }

    @Test fun `confirms the new photo from its feed reference when the success message is absent`() = runBlocking {
        val adapter = PostAdapter(confirmPublication = true, confirmsInFeed = true)
        val result = PostPhotoAction(adapter).execute("Photo 1/3 · abcdef12\nTest caption", "Photo 1/3 · abcdef12") {}

        assertTrue(result is ActionResult.Success)
        assertEquals(listOf("next", "Photo 1/3 · abcdef12\nTest caption", "share", "reveal caption"), adapter.actions)
    }

    private class PostAdapter(
        private val confirmPublication: Boolean,
        private val exposesNext: Boolean = true,
        private val advancesOnClick: Boolean = true,
        private val keyboardAfterCaption: Boolean = false,
        private val offersFacebookSharing: Boolean = false,
        private val confirmsInFeed: Boolean = false
    ) :
        AccessibilityAdapter by FakeAccessibilityAdapter() {
        val actions = mutableListOf<String>()
        private var screen = "editor"
        private var caption = ""
        private var keyboardOpen = false

        override fun activePackage(): String =
            if (screen == "other app") "com.example.other" else INSTAGRAM_PACKAGE

        override fun exists(selector: NodeSelector): Boolean = when (screen) {
            "editor" -> (exposesNext && "next" in selector.texts) ||
                "filter" in selector.texts || "overlay" in selector.texts
            "composer" -> "new post" in selector.texts || "write a caption" in selector.texts ||
                (!keyboardOpen && "share" in selector.texts) ||
                (caption.isNotEmpty() && caption.lowercase() in selector.texts)
            "posted" -> "post shared" in selector.texts
            "feed photo" -> "home" in selector.descriptions || "view insights" in selector.texts
            "feed caption" -> "home" in selector.descriptions || "photo 1/3 · abcdef12" in selector.texts
            "facebook prompt" -> "share your posts to facebook too" in selector.texts || "not now" in selector.texts
            else -> false
        }

        override fun setText(selector: NodeSelector, text: CharArray, dryRun: Boolean): Boolean {
            if (screen != "composer" || "write a caption" !in selector.texts) return false
            caption = text.concatToString()
            keyboardOpen = keyboardAfterCaption
            actions += caption
            return true
        }

        override fun dismissInstagramKeyboard(): Boolean {
            if (!keyboardOpen) return false
            keyboardOpen = false
            actions += "dismiss keyboard"
            return true
        }

        override fun click(selector: NodeSelector, dryRun: Boolean): Boolean = when {
            screen == "editor" && exposesNext && "next" in selector.texts -> {
                actions += "next"
                if (advancesOnClick) screen = "composer"
                true
            }
            screen == "composer" && "share" in selector.texts && caption.isNotEmpty() -> {
                actions += "share"
                screen = when {
                    offersFacebookSharing -> "facebook prompt"
                    confirmsInFeed -> "feed photo"
                    confirmPublication -> "posted"
                    else -> "other app"
                }
                true
            }
            screen == "facebook prompt" && "not now" in selector.texts -> {
                actions += "not now"
                screen = "posted"
                true
            }
            else -> false
        }

        override fun scrollForward(dryRun: Boolean): Boolean {
            if (screen != "feed photo") return false
            actions += "reveal caption"
            screen = "feed caption"
            return true
        }

        override suspend fun tapPhotoEditorNext(): Boolean {
            if (screen != "editor") return false
            actions += "tap next"
            screen = "composer"
            return true
        }
    }
}
