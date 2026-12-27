package com.example.socialbot.domain

enum class AutomationState {
    IDLE, OPENING_INSTAGRAM, DETECTING_SCREEN, ALREADY_LOGGED_IN, LOGIN_REQUIRED,
    ENTERING_CREDENTIALS, WAITING_FOR_LOGIN_RESULT, OTP_REQUIRED, WAITING_FOR_USER_OTP,
    SUBMITTING_OTP, LOGGED_IN, EXECUTING_TASK, VERIFYING_RESULT, COMPLETED, FAILED,
    NEEDS_USER_ACTION, CANCELLED
}

enum class ScreenType { HOME, LOGIN, OTP, SECURITY_CHECK, UNKNOWN }
enum class TaskType { LOGIN_CHECK, OPEN_PROFILE, SCROLL_AND_LIKE, POST_PHOTO, FEED_SESSION }
enum class ResultStatus { SUCCESS, FAILED, CANCELLED, NEEDS_USER_ACTION }

data class Credentials(val identifier: CharArray, val password: CharArray) {
    fun clear() { identifier.fill('\u0000'); password.fill('\u0000') }
}

data class AutomationTask(
    val id: String,
    val type: TaskType = TaskType.LOGIN_CHECK,
    val dryRun: Boolean = true,
    val targetUsername: String? = null,
    val maxPosts: Int = 1,
    val maxLikes: Int = 1,
    val delayMs: Long = 2_500,
    val approvedPhotos: List<String> = emptyList()
)

sealed interface AutomationEvent {
    data object Start : AutomationEvent
    data object AppOpened : AutomationEvent
    data class ScreenDetected(val screen: ScreenType) : AutomationEvent
    data object CredentialsEntered : AutomationEvent
    data object OtpRequested : AutomationEvent
    data object OtpSupplied : AutomationEvent
    data object LoginSucceeded : AutomationEvent
    data object BeginTask : AutomationEvent
    data object TaskSucceeded : AutomationEvent
    data class Fail(val needsUser: Boolean = false) : AutomationEvent
    data object Cancel : AutomationEvent
}

class AutomationStateMachine(initial: AutomationState = AutomationState.IDLE) {
    var state: AutomationState = initial
        private set

    fun transition(event: AutomationEvent): AutomationState {
        val next = when (event) {
            AutomationEvent.Cancel -> AutomationState.CANCELLED
            AutomationEvent.Start -> requireState(AutomationState.IDLE, AutomationState.COMPLETED, AutomationState.FAILED, AutomationState.CANCELLED).let { AutomationState.OPENING_INSTAGRAM }
            AutomationEvent.AppOpened -> from(AutomationState.OPENING_INSTAGRAM, AutomationState.DETECTING_SCREEN)
            is AutomationEvent.ScreenDetected -> when (event.screen) {
                ScreenType.HOME -> fromAny(setOf(AutomationState.DETECTING_SCREEN, AutomationState.WAITING_FOR_LOGIN_RESULT, AutomationState.SUBMITTING_OTP), AutomationState.LOGGED_IN)
                ScreenType.LOGIN -> from(AutomationState.DETECTING_SCREEN, AutomationState.LOGIN_REQUIRED)
                ScreenType.OTP -> fromAny(setOf(AutomationState.DETECTING_SCREEN, AutomationState.WAITING_FOR_LOGIN_RESULT), AutomationState.OTP_REQUIRED)
                ScreenType.SECURITY_CHECK, ScreenType.UNKNOWN -> AutomationState.NEEDS_USER_ACTION
            }
            AutomationEvent.CredentialsEntered -> from(AutomationState.ENTERING_CREDENTIALS, AutomationState.WAITING_FOR_LOGIN_RESULT)
            AutomationEvent.OtpRequested -> from(AutomationState.OTP_REQUIRED, AutomationState.WAITING_FOR_USER_OTP)
            AutomationEvent.OtpSupplied -> from(AutomationState.WAITING_FOR_USER_OTP, AutomationState.SUBMITTING_OTP)
            AutomationEvent.LoginSucceeded -> AutomationState.LOGGED_IN
            AutomationEvent.BeginTask -> from(AutomationState.LOGGED_IN, AutomationState.EXECUTING_TASK)
            AutomationEvent.TaskSucceeded -> AutomationState.COMPLETED
            is AutomationEvent.Fail -> if (event.needsUser) AutomationState.NEEDS_USER_ACTION else AutomationState.FAILED
        }
        state = next
        return next
    }

    fun markEnteringCredentials() { state = from(AutomationState.LOGIN_REQUIRED, AutomationState.ENTERING_CREDENTIALS) }
    private fun from(expected: AutomationState, next: AutomationState): AutomationState { check(state == expected) { "Illegal transition from $state" }; return next }
    private fun fromAny(expected: Set<AutomationState>, next: AutomationState): AutomationState { check(state in expected) { "Illegal transition from $state" }; return next }
    private fun requireState(vararg allowed: AutomationState) { check(state in allowed) { "Illegal transition from $state" } }
}
