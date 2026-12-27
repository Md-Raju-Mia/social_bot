package com.example.socialbot.ui

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.socialbot.automation.AutomationController
import com.example.socialbot.automation.AutomationStatus
import com.example.socialbot.data.ActivityLogEntity
import com.example.socialbot.security.CredentialVault
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class DashboardViewModel @Inject constructor(
    private val controller: AutomationController,
    private val vault: CredentialVault,
    logs: com.example.socialbot.data.ActivityLogRepository
) : ViewModel() {
    val status: StateFlow<AutomationStatus> = controller.status
    val logs: StateFlow<List<ActivityLogEntity>> = logs.logs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun hasCredentials() = vault.hasCredentials()
    fun saveCredentials(identifier: String, password: String) {
        val id = identifier.toCharArray(); val pass = password.toCharArray()
        try { vault.save(id, pass) } finally { id.fill('\u0000'); pass.fill('\u0000') }
    }
    fun clearCredentials() = vault.clear()
    fun start(dryRun: Boolean) = controller.start(dryRun)
    fun startFeedSession(photos: List<Uri>) = controller.startFeedSession(photos)
    fun openProfile(username: String, dryRun: Boolean) = controller.openProfile(username, dryRun)
    fun scrollAndLike(dryRun: Boolean) = controller.scrollAndLike(dryRun)
    fun postPhoto(intent: Intent, caption: String) = controller.postPhoto(intent, caption)
    fun stop() = controller.stop()
    fun emergencyStop() = controller.emergencyStop()
    fun submitOtp(code: String) = controller.submitOtp(code.toCharArray())
}
