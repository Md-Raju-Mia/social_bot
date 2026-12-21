package com.example.socialbot.automation.actions

import com.example.socialbot.accessibility.FakeAccessibilityAdapter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenProfileActionTest {
    @Test fun `dry run finds search without tapping`() = runBlocking {
        val fake = FakeAccessibilityAdapter()
        val result = OpenProfileAction(fake).execute("example_user", dryRun = true)
        assertTrue(result is ActionResult.Success)
        assertTrue(fake.intendedActions.isEmpty())
    }

    @Test fun `invalid username stops safely`() = runBlocking {
        val fake = FakeAccessibilityAdapter()
        val result = OpenProfileAction(fake).execute("not a valid username", dryRun = false)
        assertTrue(result is ActionResult.NeedsUser)
        assertTrue(fake.intendedActions.isEmpty())
    }

    @Test fun `username normalization accepts at sign`() = runBlocking {
        val fake = FakeAccessibilityAdapter()
        val result = OpenProfileAction(fake).execute("@Example.User", dryRun = true)
        assertEquals(ActionResult.Success("Dry-run found Search; no navigation or typing performed"), result)
    }
}
