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

    private class PostAdapter(private val confirmPublication: Boolean, private val exposesNext: Boolean = true) :
        AccessibilityAdapter by FakeAccessibilityAdapter() {
        val actions = mutableListOf<String>()
        private var screen = "editor"
        private var caption = ""

        override fun activePackage(): String =
            if (screen == "other app") "com.example.other" else INSTAGRAM_PACKAGE

        override fun exists(selector: NodeSelector): Boolean = when (screen) {
            "editor" -> (exposesNext && "next" in selector.texts) ||
                "filter" in selector.texts || "overlay" in selector.texts
            "composer" -> "new post" in selector.texts || "write a caption" in selector.texts ||
                "share" in selector.texts || (caption.isNotEmpty() && caption.lowercase() in selector.texts)
            "posted" -> "post shared" in selector.texts
            else -> false
        }

        override fun setText(selector: NodeSelector, text: CharArray, dryRun: Boolean): Boolean {
            if (screen != "composer" || "write a caption" !in selector.texts) return false
            caption = text.concatToString()
            actions += caption
            return true
        }

        override fun click(selector: NodeSelector, dryRun: Boolean): Boolean = when {
            screen == "editor" && exposesNext && "next" in selector.texts -> {
                actions += "next"
                screen = "composer"
                true
            }
            screen == "composer" && "share" in selector.texts && caption.isNotEmpty() -> {
                actions += "share"
                screen = if (confirmPublication) "posted" else "other app"
                true
            }
            else -> false
        }

        override fun tapPhotoEditorNext(): Boolean {
            if (screen != "editor") return false
            actions += "tap next"
            screen = "composer"
            return true
        }
    }
}
