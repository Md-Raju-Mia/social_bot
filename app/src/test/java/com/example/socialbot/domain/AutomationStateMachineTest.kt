package com.example.socialbot.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AutomationStateMachineTest {
    @Test fun `already logged in path completes`() {
        val machine = AutomationStateMachine()
        assertEquals(AutomationState.OPENING_INSTAGRAM, machine.transition(AutomationEvent.Start))
        assertEquals(AutomationState.DETECTING_SCREEN, machine.transition(AutomationEvent.AppOpened))
        assertEquals(AutomationState.LOGGED_IN, machine.transition(AutomationEvent.ScreenDetected(ScreenType.HOME)))
        assertEquals(AutomationState.COMPLETED, machine.transition(AutomationEvent.TaskSucceeded))
    }

    @Test fun `login and otp path pauses then logs in`() {
        val machine = AutomationStateMachine()
        machine.transition(AutomationEvent.Start)
        machine.transition(AutomationEvent.AppOpened)
        machine.transition(AutomationEvent.ScreenDetected(ScreenType.LOGIN))
        machine.markEnteringCredentials()
        machine.transition(AutomationEvent.CredentialsEntered)
        machine.transition(AutomationEvent.ScreenDetected(ScreenType.OTP))
        assertEquals(AutomationState.WAITING_FOR_USER_OTP, machine.transition(AutomationEvent.OtpRequested))
        assertEquals(AutomationState.SUBMITTING_OTP, machine.transition(AutomationEvent.OtpSupplied))
        assertEquals(AutomationState.LOGGED_IN, machine.transition(AutomationEvent.LoginSucceeded))
    }

    @Test fun `unknown screen needs user action`() {
        val machine = AutomationStateMachine()
        machine.transition(AutomationEvent.Start); machine.transition(AutomationEvent.AppOpened)
        assertEquals(AutomationState.NEEDS_USER_ACTION, machine.transition(AutomationEvent.ScreenDetected(ScreenType.UNKNOWN)))
    }

    @Test fun `illegal transition is rejected`() {
        assertThrows(IllegalStateException::class.java) { AutomationStateMachine().transition(AutomationEvent.AppOpened) }
    }
}
