package com.example.socialbot.ui

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.socialbot.accessibility.InstagramAccessibilityService
import com.example.socialbot.domain.AutomationState
import java.text.DateFormat
import java.util.Date

private enum class Page { SETUP, DASHBOARD, LOGS }

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun SocialBotAppUi(vm: DashboardViewModel = hiltViewModel()) {
    MaterialTheme(colorScheme = lightColorScheme()) {
        var page by rememberSaveable { mutableStateOf(Page.DASHBOARD) }
        val status by vm.status.collectAsStateWithLifecycle()
        val context = LocalContext.current
        val accessibilityEnabled = rememberAccessibilityEnabled(context)
        val preferences = remember(context) { context.getSharedPreferences("onboarding", Context.MODE_PRIVATE) }
        var showOnboarding by rememberSaveable {
            mutableStateOf(!preferences.getBoolean("accessibility_explained", false))
        }
        if (showOnboarding && accessibilityEnabled == false) {
            fun dismissOnboarding() {
                preferences.edit().putBoolean("accessibility_explained", true).apply()
                showOnboarding = false
            }
            AlertDialog(
                onDismissRequest = ::dismissOnboarding,
                title = { Text("Enable Instagram automation") },
                text = { Text("Social Bot uses Accessibility to read Instagram controls and tap them during tasks you start. To enable it, turn on Social Bot in Android Accessibility settings.") },
                confirmButton = {
                    Button(onClick = {
                        dismissOnboarding()
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }) { Text("Open Accessibility settings") }
                },
                dismissButton = { TextButton(onClick = ::dismissOnboarding) { Text("Later") } }
            )
        }
        Scaffold(
            topBar = { TopAppBar(title = { Text("Instagram Task Assistant") }) },
            bottomBar = {
                NavigationBar {
                    Page.entries.forEach { item ->
                        NavigationBarItem(selected = page == item, onClick = { page = item },
                            icon = { Text(if (item == Page.SETUP) "⚙" else if (item == Page.DASHBOARD) "▶" else "≡") },
                            label = { Text(item.name.lowercase().replaceFirstChar(Char::uppercase)) })
                    }
                }
            }
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                when (page) {
                    Page.SETUP -> SetupScreen(vm)
                    Page.DASHBOARD -> if (status.state == AutomationState.WAITING_FOR_USER_OTP) OtpScreen(vm) else DashboardScreen(vm, accessibilityEnabled == true)
                    Page.LOGS -> LogsScreen(vm)
                }
            }
        }
    }
}

@Composable
private fun SetupScreen(vm: DashboardViewModel) {
    val context = LocalContext.current
    var identifier by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var consent by rememberSaveable { mutableStateOf(false) }
    var saved by remember { mutableStateOf(vm.hasCredentials()) }
    val accessibilityEnabled = rememberAccessibilityEnabled(context)
    val notificationAllowed = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Text("Setup & explicit consent", style = MaterialTheme.typography.titleLarge) }
        item { Text("This service reads labels and performs taps/typing only inside official Instagram after you start a task. It may expose on-screen Instagram content to this app. It never bypasses verification. Instagram terms and account restrictions may apply.") }
        item { Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(consent, { consent = it }); Text("I understand and explicitly consent") } }
        item { OutlinedTextField(identifier, { identifier = it }, label = { Text("Username / email / phone") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
        item { OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth()) }
        item {
            Button(enabled = consent && identifier.isNotBlank() && password.isNotEmpty(), onClick = {
                vm.saveCredentials(identifier, password); identifier = ""; password = ""; saved = true
            }) { Text(if (saved) "Replace secure credentials" else "Save securely") }
            Spacer(Modifier.width(8.dp))
            TextButton(enabled = saved, onClick = { vm.clearCredentials(); saved = false }) { Text("Clear") }
        }
        item { StatusRow("Accessibility service", accessibilityEnabled == true) }
        item { Button(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Open Accessibility settings") } }
        item { StatusRow("Notification permission", notificationAllowed) }
        item { Button(onClick = { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }) { Text("Open notification settings") } }
        item { Text("Notification access/SMS are not required in Phase 1. OTP entry is manual and the code is never stored.", style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable private fun StatusRow(label: String, enabled: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) { Text(if (enabled) "✓" else "!", color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error); Spacer(Modifier.width(8.dp)); Text("$label: ${if (enabled) "ready" else "not enabled"}") }
}

@Composable
private fun DashboardScreen(vm: DashboardViewModel, accessibilityEnabled: Boolean) {
    val context = LocalContext.current
    val status by vm.status.collectAsStateWithLifecycle()
    val idle = status.state in setOf(
        AutomationState.IDLE, AutomationState.COMPLETED, AutomationState.FAILED,
        AutomationState.CANCELLED, AutomationState.NEEDS_USER_ACTION
    )
    val pickSessionPhotos = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(20)
    ) { photos -> if (idle && accessibilityEnabled) vm.startFeedSession(photos) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            status.pendingUserAction ?: status.message,
            style = MaterialTheme.typography.titleMedium
        )
        when {
            !idle -> Button(
                onClick = vm::stop,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) { Text("Stop bot") }
            !accessibilityEnabled -> Button(
                onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            ) { Text("Enable Accessibility") }
            else -> {
                Button(onClick = {
                    pickSessionPhotos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text("Start bot") }
                Text(
                    "Choose photos once for this session. The bot opens Instagram, scrolls, likes, and posts one photo per round.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun OtpScreen(vm: DashboardViewModel) {
    var otp by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Instagram verification code", style = MaterialTheme.typography.titleLarge)
        Text("Enter the code manually. CAPTCHA, approval, biometric, or unknown verification must be completed manually outside this automation.")
        OutlinedTextField(otp, { if (it.length <= 10 && it.all(Char::isDigit)) otp = it }, label = { Text("OTP") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword))
        Button(enabled = otp.isNotBlank(), onClick = { val submitted = otp; otp = ""; vm.submitOtp(submitted) }) { Text("Submit") }
        OutlinedButton(onClick = vm::stop) { Text("Cancel automation") }
    }
}

@Composable
private fun LogsScreen(vm: DashboardViewModel) {
    val logs by vm.logs.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Text("Activity log", style = MaterialTheme.typography.titleLarge) }
        items(logs, key = { it.id }) { log ->
            Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
                Text("${log.taskType} — ${log.status}")
                Text(DateFormat.getDateTimeInstance().format(Date(log.timestamp)), style = MaterialTheme.typography.bodySmall)
                Text(log.message)
            } }
        }
    }
}

@Composable
private fun rememberAccessibilityEnabled(context: Context): Boolean? {
    var enabled by remember { mutableStateOf<Boolean?>(null) }
    LifecycleResumeEffect(context) {
        val manager = context.getSystemService(AccessibilityManager::class.java)
        enabled = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.name == InstagramAccessibilityService::class.java.name }
        onPauseOrDispose { }
    }
    return enabled
}
