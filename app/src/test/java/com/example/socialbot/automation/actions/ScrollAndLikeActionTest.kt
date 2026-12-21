package com.example.socialbot.automation.actions

import com.example.socialbot.accessibility.FakeAccessibilityAdapter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollAndLikeActionTest {
    @Test fun `dry run inspects only current screen without actions`() = runBlocking {
        val fake = FakeAccessibilityAdapter()
        val result = ScrollAndLikeAction(fake).execute(maxPosts = 3, maxLikes = 2, delayMs = 1_500, dryRun = true)
        assertTrue(result is ActionResult.Success)
        assertTrue((result as ActionResult.Success).message.contains("Like=found"))
        assertTrue(fake.intendedActions.isEmpty())
    }

    @Test fun `leaving Instagram stops batch`() = runBlocking {
        val fake = FakeAccessibilityAdapter(connected = false)
        val result = ScrollAndLikeAction(fake).execute(3, 2, 1_500, dryRun = false)
        assertTrue(result is ActionResult.NeedsUser)
        assertTrue(fake.intendedActions.isEmpty())
    }
}
