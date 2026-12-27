package com.example.socialbot.automation.actions

import com.example.socialbot.accessibility.FakeAccessibilityAdapter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollAndLikeActionTest {
    @Test fun `session scans the rest of the batch after reaching its like limit`() = runBlocking {
        val fake = FakeAccessibilityAdapter()
        val result = ScrollAndLikeAction(fake).execute(3, 1, 1_500, dryRun = true, scanFullBatch = true)
        assertTrue(result is ActionResult.Success)
        assertTrue((result as ActionResult.Success).message.contains("checked 3 posts, would like 1"))
        assertTrue(fake.intendedActions.count { it.startsWith("SCROLL") } == 2)
    }

    @Test fun `preview scrolls but never clicks Like`() = runBlocking {
        val fake = FakeAccessibilityAdapter()
        val result = ScrollAndLikeAction(fake).execute(maxPosts = 3, maxLikes = 2, delayMs = 1_500, dryRun = true)
        assertTrue(result is ActionResult.Success)
        assertTrue((result as ActionResult.Success).message.contains("would like 2"))
        assertTrue(fake.intendedActions.none { it.startsWith("CLICK") })
        assertTrue(fake.intendedActions.count { it.startsWith("SCROLL") } == 1)
    }

    @Test fun `leaving Instagram stops batch`() = runBlocking {
        val fake = FakeAccessibilityAdapter(connected = false)
        val result = ScrollAndLikeAction(fake).execute(3, 2, 1_500, dryRun = false)
        assertTrue(result is ActionResult.NeedsUser)
        assertTrue(fake.intendedActions.isEmpty())
    }
}
