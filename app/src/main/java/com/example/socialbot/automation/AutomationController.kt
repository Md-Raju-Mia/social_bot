package com.example.socialbot.automation

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.example.socialbot.MainActivity
import com.example.socialbot.R
import com.example.socialbot.accessibility.AccessibilityAdapter
import com.example.socialbot.accessibility.AndroidAccessibilityAdapter.Companion.INSTAGRAM_PACKAGE
import com.example.socialbot.accessibility.InstagramSelectors
import com.example.socialbot.automation.actions.ActionResult
import com.example.socialbot.automation.actions.OpenProfileAction
import com.example.socialbot.automation.actions.PostPhotoAction
import com.example.socialbot.automation.actions.ScrollAndLikeAction
import com.example.socialbot.data.ActivityLogRepository
import com.example.socialbot.domain.*
import com.example.socialbot.security.CredentialVault
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

data class AutomationStatus(
    val state: AutomationState = AutomationState.IDLE,
    val taskId: String? = null,
    val message: String = "Ready",
    val pendingUserAction: String? = null,
    val dryRun: Boolean = true
)

@Singleton
class AutomationController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val adapter: AccessibilityAdapter,
    private val vault: CredentialVault,
    private val logs: ActivityLogRepository,
    private val openProfileAction: OpenProfileAction,
    private val scrollAndLikeAction: ScrollAndLikeAction,
    private val postPhotoAction: PostPhotoAction
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val startMutex = Mutex()
    private val uiChanges = Channel<Unit>(Channel.CONFLATED)
    private val otpInput = Channel<CharArray>(Channel.RENDEZVOUS)
    private var job: Job? = null
    private var activeTaskType = TaskType.LOGIN_CHECK
    private var machine = AutomationStateMachine()
    private val mutableStatus = MutableStateFlow(AutomationStatus())
    val status: StateFlow<AutomationStatus> = mutableStatus

    fun start(dryRun: Boolean) {
        scope.launch { startMutex.withLock {
            if (job?.isActive == true) return@withLock
            job = scope.launch { runTask(AutomationTask(UUID.randomUUID().toString(), dryRun = dryRun)) }
        } }
    }

    fun startFeedSession(photos: List<Uri>) {
        val approvedPhotos = photos.distinct().map(Uri::toString)
        if (approvedPhotos.isEmpty()) return
        scope.launch { startMutex.withLock {
            if (job?.isActive == true) return@withLock
            job = scope.launch {
                runTask(AutomationTask(
                    id = UUID.randomUUID().toString(),
                    type = TaskType.FEED_SESSION,
                    dryRun = false,
                    approvedPhotos = approvedPhotos
                ))
            }
        } }
    }

    fun openProfile(username: String, dryRun: Boolean) {
        val normalized = username.trim().removePrefix("@")
        scope.launch { startMutex.withLock {
            if (job?.isActive == true) return@withLock
            job = scope.launch { runTask(AutomationTask(UUID.randomUUID().toString(), TaskType.OPEN_PROFILE, dryRun, normalized)) }
        } }
    }

    fun scrollAndLike(dryRun: Boolean) {
        scope.launch { startMutex.withLock {
            if (job?.isActive == true) return@withLock
            job = scope.launch { runTask(AutomationTask(UUID.randomUUID().toString(), TaskType.SCROLL_AND_LIKE, dryRun, maxPosts = 20, maxLikes = 2)) }
        } }
    }

    fun postPhoto(intent: Intent, caption: String) {
        scope.launch { startMutex.withLock {
            if (job?.isActive == true) return@withLock
            job = scope.launch post@{
                val task = AutomationTask(UUID.randomUUID().toString(), TaskType.POST_PHOTO, dryRun = false)
                activeTaskType = task.type
                machine = AutomationStateMachine()
                move(AutomationEvent.Start, task, "Opening Instagram’s photo editor")
                if (!adapter.isConnected()) return@post needsUser(task, "Enable Accessibility and try again.")
                try {
                    withContext(Dispatchers.Main.immediate) {
                        context.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                } catch (_: ActivityNotFoundException) {
                    return@post needsUser(task, "Instagram Feed could not open this photo.")
                } catch (_: SecurityException) {
                    return@post needsUser(task, "Instagram could not access the photo. Check photo permissions.")
                }
                update(AutomationState.EXECUTING_TASK, "Preparing the Instagram post", task)
                when (val result = postPhotoAction.execute(caption) {
                    update(AutomationState.VERIFYING_RESULT, "Submitting the Instagram post", task)
                }) {
                    is ActionResult.Success -> complete(task, result.message)
                    is ActionResult.NeedsUser -> needsUser(task, result.message)
                }
            }
        } }
    }

    fun stop(reason: String = "Stopped by user") {
        job?.cancel(CancellationException(reason))
        job = null
        machine = AutomationStateMachine(AutomationState.CANCELLED)
        update(AutomationState.CANCELLED, reason)
        scope.launch { logs.record(activeTaskType, ResultStatus.CANCELLED, reason) }
    }

    fun emergencyStop() = stop("Emergency stop")
    fun signalUiChanged() { uiChanges.trySend(Unit) }

    fun submitOtp(value: CharArray) {
        if (machine.state != AutomationState.WAITING_FOR_USER_OTP || value.isEmpty()) { value.fill('\u0000'); return }
        if (!otpInput.trySend(value).isSuccess) value.fill('\u0000')
    }

    private suspend fun runTask(task: AutomationTask) {
        activeTaskType = task.type
        machine = AutomationStateMachine()
        try {
            move(AutomationEvent.Start, task, "Opening official Instagram")
            if (!isInstagramInstalled()) return fail(task, "Official Instagram app is not installed")
            if (!adapter.isConnected()) return needsUser(task, "Enable the Accessibility service, then retry")
            context.packageManager.getLaunchIntentForPackage(INSTAGRAM_PACKAGE)?.also {
                it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); context.startActivity(it)
            } ?: return fail(task, "Instagram launch activity was not found")
            delay(800)
            move(AutomationEvent.AppOpened, task, "Detecting Instagram screen")
            when (val screen = awaitKnownScreen()) {
                ScreenType.HOME -> onLoggedIn(task, already = true)
                ScreenType.LOGIN -> login(task)
                ScreenType.OTP -> requestOtp(task)
                ScreenType.SECURITY_CHECK -> needsUser(task, "Instagram requires a security check; complete it manually")
                ScreenType.UNKNOWN -> needsUser(task, "Screen could not be identified safely")
            }
        } catch (cancelled: CancellationException) {
            update(AutomationState.CANCELLED, cancelled.message ?: "Cancelled", task)
        } catch (_: IllegalStateException) {
            fail(task, "Automation entered an invalid state")
        } catch (_: SecurityException) {
            fail(task, "Android blocked the requested operation")
        } catch (_: Exception) {
            fail(task, "Unexpected non-sensitive automation error")
        }
    }

    private suspend fun login(task: AutomationTask) {
        move(AutomationEvent.ScreenDetected(ScreenType.LOGIN), task, "Login required")
        val credentials = vault.load() ?: return needsUser(task, "Save credentials in Setup first")
        try {
            machine.markEnteringCredentials(); update(machine.state, if (task.dryRun) "Dry-run: would enter credentials" else "Entering credentials", task)
            val userFound = adapter.setText(InstagramSelectors.username, credentials.identifier, task.dryRun)
            val passFound = adapter.setText(InstagramSelectors.password, credentials.password, task.dryRun)
            val loginFound = adapter.click(InstagramSelectors.loginButton, task.dryRun)
            if (!userFound || !passFound || !loginFound) return needsUser(task, "Required login controls were not found confidently")
            if (task.dryRun) {
                move(AutomationEvent.CredentialsEntered, task, "Dry-run verified login controls; no typing or tap performed")
                machine.transition(AutomationEvent.TaskSucceeded)
                update(machine.state, "Dry-run completed", task)
                logs.record(task.type, ResultStatus.SUCCESS, "Dry-run completed")
                return
            }
            move(AutomationEvent.CredentialsEntered, task, "Waiting for login result")
            when (awaitKnownScreen(20_000)) {
                ScreenType.HOME -> onLoggedIn(task, already = false)
                ScreenType.OTP -> requestOtp(task)
                ScreenType.SECURITY_CHECK -> needsUser(task, "Security verification requires manual intervention")
                ScreenType.LOGIN -> fail(task, "Login was not accepted; credentials may be incorrect")
                ScreenType.UNKNOWN -> needsUser(task, "Login result is ambiguous")
            }
        } finally { credentials.clear() }
    }

    private suspend fun requestOtp(task: AutomationTask) {
        if (machine.state == AutomationState.DETECTING_SCREEN) machine.transition(AutomationEvent.ScreenDetected(ScreenType.OTP))
        else machine.transition(AutomationEvent.ScreenDetected(ScreenType.OTP))
        move(AutomationEvent.OtpRequested, task, "Waiting for your OTP", "Enter the code shown/sent by Instagram")
        notifyOtpRequired()
        val otp = otpInput.receive()
        try {
            launchInstagram()
            delay(500)
            move(AutomationEvent.OtpSupplied, task, "Submitting one-time code")
            val field = adapter.setText(InstagramSelectors.otp, otp, task.dryRun)
            val button = adapter.click(InstagramSelectors.continueButton, task.dryRun)
            if (!field || !button) return needsUser(task, "OTP controls were not found confidently")
            if (task.dryRun) return complete(task, "Dry-run found OTP controls; code was not entered")
            when (awaitKnownScreen(20_000)) {
                ScreenType.HOME -> onLoggedIn(task, already = false)
                ScreenType.SECURITY_CHECK -> needsUser(task, "Additional verification requires manual intervention")
                else -> needsUser(task, "OTP result could not be verified")
            }
        } finally { otp.fill('\u0000') }
    }

    private suspend fun onLoggedIn(task: AutomationTask, already: Boolean) {
        if (machine.state == AutomationState.DETECTING_SCREEN) machine.transition(AutomationEvent.ScreenDetected(ScreenType.HOME))
        else if (machine.state != AutomationState.LOGGED_IN) machine.transition(AutomationEvent.LoginSucceeded)
        update(machine.state, if (already) "Already logged in" else "Login successful", task)
        when (task.type) {
            TaskType.LOGIN_CHECK -> complete(task, "Phase 1 login check completed")
            TaskType.OPEN_PROFILE -> executeOpenProfile(task)
            TaskType.SCROLL_AND_LIKE -> executeScrollAndLike(task)
            TaskType.POST_PHOTO -> fail(task, "Photo posting must start from the gallery.")
            TaskType.FEED_SESSION -> executeFeedSession(task)
        }
    }

    private suspend fun executeFeedSession(task: AutomationTask) {
        move(AutomationEvent.BeginTask, task, "Starting automatic feed rounds")
        val photos = task.approvedPhotos
        for ((index, photo) in photos.withIndex()) {
            val round = "Round ${index + 1}/${photos.size}"
            val postReference = "Photo ${index + 1}/${photos.size} · ${task.id.take(8)}"
            val caption = "$postReference\n$POST_CAPTION"
            val uri = Uri.parse(photo)
            val intent = instagramFeedIntent(context, uri, context.contentResolver.getType(uri) ?: "image/*", caption)
                ?: return needsUser(task, "$round: Instagram Feed could not open the approved photo.")
            update(AutomationState.EXECUTING_TASK, "$round: scrolling and liking feed posts", task)
            when (val result = scrollAndLikeAction.execute(20, 10, task.delayMs, false, scanFullBatch = true)) {
                is ActionResult.NeedsUser -> return needsUser(task, "$round: ${result.message}")
                is ActionResult.Success -> logs.record(task.type, ResultStatus.SUCCESS, "$round: ${result.message}")
            }
            currentCoroutineContext().ensureActive()
            update(AutomationState.EXECUTING_TASK, "$round: preparing approved photo", task)
            withContext(Dispatchers.Main.immediate) {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            when (val result = postPhotoAction.execute(caption, postReference) {
                update(AutomationState.VERIFYING_RESULT, "$round: submitting the photo", task)
            }) {
                is ActionResult.NeedsUser -> return needsUser(task, "$round: ${result.message}")
                is ActionResult.Success -> logs.record(task.type, ResultStatus.SUCCESS, "$round: ${result.message}")
            }
            if (index < photos.lastIndex) {
                val homeAvailable = withTimeoutOrNull(8_000) {
                    while (adapter.activePackage() == INSTAGRAM_PACKAGE &&
                        !adapter.exists(InstagramSelectors.homeTab)) delay(150)
                    adapter.activePackage() == INSTAGRAM_PACKAGE && adapter.exists(InstagramSelectors.homeTab)
                } == true
                if (!homeAvailable || !adapter.click(InstagramSelectors.homeTab, false)) {
                    return needsUser(task, "$round: photo posted, but Instagram Home could not be reopened.")
                }
                delay(900)
                if (adapter.activePackage() != INSTAGRAM_PACKAGE || !adapter.refreshFeed()) {
                    return needsUser(task, "$round: photo posted, but the feed could not be refreshed.")
                }
                delay(2_000)
            }
        }
        complete(task, "Finished ${photos.size} rounds. All approved photos were posted.")
    }

    private suspend fun executeScrollAndLike(task: AutomationTask) {
        move(AutomationEvent.BeginTask, task, "Checking feed posts")
        when (val result = scrollAndLikeAction.execute(task.maxPosts, task.maxLikes, task.delayMs, task.dryRun)) {
            is ActionResult.Success -> complete(task, result.message)
            is ActionResult.NeedsUser -> needsUser(task, result.message)
        }
    }

    private suspend fun executeOpenProfile(task: AutomationTask) {
        val username = task.targetUsername ?: return needsUser(task, "Target username is required")
        move(AutomationEvent.BeginTask, task, if (task.dryRun) "Dry-run: checking profile navigation" else "Opening @$username")
        when (val result = openProfileAction.execute(username, task.dryRun)) {
            is ActionResult.Success -> complete(task, result.message)
            is ActionResult.NeedsUser -> needsUser(task, result.message)
        }
    }

    private suspend fun complete(task: AutomationTask, message: String) {
        machine.transition(AutomationEvent.TaskSucceeded); update(machine.state, message, task)
        logs.record(task.type, ResultStatus.SUCCESS, message)
    }
    private suspend fun fail(task: AutomationTask, message: String) {
        machine.transition(AutomationEvent.Fail()); update(machine.state, message, task)
        logs.record(task.type, ResultStatus.FAILED, message)
    }
    private suspend fun needsUser(task: AutomationTask, message: String) {
        machine.transition(AutomationEvent.Fail(needsUser = true)); update(machine.state, message, task, message)
        logs.record(task.type, ResultStatus.NEEDS_USER_ACTION, message)
    }
    private fun move(event: AutomationEvent, task: AutomationTask, message: String, pending: String? = null) {
        machine.transition(event); update(machine.state, message, task, pending)
    }
    private fun update(state: AutomationState, message: String, task: AutomationTask? = null, pending: String? = null) {
        mutableStatus.value = AutomationStatus(state, task?.id ?: mutableStatus.value.taskId, message, pending, task?.dryRun ?: mutableStatus.value.dryRun)
    }

    private suspend fun awaitKnownScreen(timeoutMs: Long = 8_000): ScreenType = withTimeoutOrNull(timeoutMs) {
        while (true) {
            if (adapter.activePackage() != INSTAGRAM_PACKAGE) { delay(200); continue }
            adapter.detectScreen().takeIf { it != ScreenType.UNKNOWN }?.let { return@withTimeoutOrNull it }
            withTimeoutOrNull(500) { uiChanges.receive() }
        }
        @Suppress("UNREACHABLE_CODE") ScreenType.UNKNOWN
    } ?: ScreenType.UNKNOWN

    private fun isInstagramInstalled(): Boolean = try { context.packageManager.getPackageInfo(INSTAGRAM_PACKAGE, 0); true } catch (_: PackageManager.NameNotFoundException) { false }
    private fun launchInstagram() { context.packageManager.getLaunchIntentForPackage(INSTAGRAM_PACKAGE)?.let { it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); context.startActivity(it) } }

    private fun notifyOtpRequired() {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("otp_required", "OTP requests", NotificationManager.IMPORTANCE_HIGH))
        val intent = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(context, 7, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.notify(7, NotificationCompat.Builder(context, "otp_required")
            .setSmallIcon(R.mipmap.ic_launcher).setContentTitle("Instagram code required")
            .setContentText("Open the assistant and enter the code manually")
            .setContentIntent(pending).setAutoCancel(true).build())
    }
}
