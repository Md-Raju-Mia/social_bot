# Instagram Task Assistant — Phase 1

## Understanding and boundaries

This private Android app controls only the installed official Instagram app (`com.instagram.android`) through an explicitly enabled `AccessibilityService`. It does not use Instagram APIs, browser automation, modified APKs, root, screenshots, CAPTCHA bypass, or private endpoints. Phase 1 opens Instagram, classifies login/home/OTP/unknown screens, enters Keystore-protected credentials, pauses for a manually supplied OTP, verifies login, and supports stop/emergency stop and dry-run.

Instagram can change its UI at any time. Accessibility nodes may be incomplete, localized labels vary, and use may violate Instagram terms or trigger restrictions. The engine therefore uses conservative multi-signal selectors, package checks, bounded waits, and stops on ambiguity. Android requires the user to enable Accessibility manually. Account safety cannot be guaranteed.

## Architecture

```text
Compose UI -> DashboardViewModel -> AutomationController -> pure state machine
                                      | -> AccessibilityAdapter -> official Instagram
                                      | -> CredentialVault (Keystore AES-GCM)
                                      + -> LogRepository (Room, sanitized)

InstagramAccessibilityService -> AutomationRuntime -> Controller
```

- `ui`: consent/setup/dashboard/OTP/log screens and immutable UI state.
- `domain`: states, events, screen types, tasks and legal transitions.
- `automation`: coroutine orchestrator, lock/cancellation, Phase 1 actions.
- `accessibility`: service, adapter abstraction, node traversal and centralized selectors.
- `security`: Android Keystore-backed credential vault; OTP is memory-only.
- `data`: Room for non-sensitive activity records only.
- `di`: Hilt modules.

## State machine

```text
IDLE -> OPENING_INSTAGRAM -> DETECTING_SCREEN
  -> ALREADY_LOGGED_IN -> LOGGED_IN -> EXECUTING_TASK -> VERIFYING_RESULT -> COMPLETED
  -> LOGIN_REQUIRED -> ENTERING_CREDENTIALS -> WAITING_FOR_LOGIN_RESULT
       -> OTP_REQUIRED -> WAITING_FOR_USER_OTP -> SUBMITTING_OTP -> LOGGED_IN
       -> FAILED / NEEDS_USER_ACTION
Any active state -> CANCELLED
Unknown/CAPTCHA/approval/biometric/account ambiguity -> NEEDS_USER_ACTION
```

A mutex and task ID prevent duplicate starts. Cancellation propagates through the running coroutine. The app stops if the foreground package is not Instagram, except during the intentional OTP handoff to this app.

## Project structure

```text
app/src/main/java/com/example/socialbot/
  SocialBotApp.kt, MainActivity.kt
  accessibility/  service, adapter, selector repository
  automation/     controller and process runtime
  data/           Room entity/DAO/database/repository
  di/             Hilt modules
  domain/         models and pure state machine
  security/       Keystore credential vault
  ui/             view-model and Compose screens
app/src/main/res/xml/instagram_accessibility_service.xml
app/src/test/.../AutomationStateMachineTest.kt, FakeAccessibilityAdapter.kt
```

## Phase 1 implementation plan

1. Compose/Hilt/Room/API 26 configuration and backup exclusions.
2. AES-GCM credential storage with a non-exportable Android Keystore key.
3. Pure state machine, controller task lock/cancellation, sanitized Room logging.
4. Accessibility service, official-package guard, multilingual selector fallbacks, dry-run.
5. Setup/consent/dashboard/OTP/log UI and settings shortcuts.
6. Fake adapter and state-machine tests, then build/test.

Phase 2 now begins with safe exact-username profile navigation through Search. Later Phase 2 segments add like/comment, confirmations, delays and result checks. Phase 3 adds media creation, own-post deletion, sharing, picker handling and stronger recovery/configuration.
