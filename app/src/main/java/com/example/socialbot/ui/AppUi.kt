package com.example.socialbot.ui

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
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
                    Page.DASHBOARD -> if (status.state == AutomationState.WAITING_FOR_USER_OTP) OtpScreen(vm) else DashboardScreen(vm)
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
        item { StatusRow("Accessibility service", accessibilityEnabled) }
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
private fun DashboardScreen(vm: DashboardViewModel) {
    val status by vm.status.collectAsStateWithLifecycle()
    var dryRun by rememberSaveable { mutableStateOf(true) }
    var targetUsername by rememberSaveable { mutableStateOf("") }
    var maxPosts by rememberSaveable { mutableStateOf("5") }
    var maxLikes by rememberSaveable { mutableStateOf("2") }
    var confirmed by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Dashboard", style = MaterialTheme.typography.titleLarge)
        Text("State: ${status.state}")
        Text("Current task: ${status.taskId ?: "None"}")
        Text("Last result: ${status.message}")
        status.pendingUserAction?.let { Text("Pending: $it", color = MaterialTheme.colorScheme.error) }
        Row(verticalAlignment = Alignment.CenterVertically) { Switch(dryRun, { dryRun = it }); Spacer(Modifier.width(8.dp)); Text("Dry-run (no typing/taps)") }
        Button(onClick = { vm.start(dryRun) }, enabled = status.state !in setOf(AutomationState.OPENING_INSTAGRAM, AutomationState.DETECTING_SCREEN, AutomationState.ENTERING_CREDENTIALS, AutomationState.WAITING_FOR_LOGIN_RESULT, AutomationState.SUBMITTING_OTP)) { Text("Start Instagram Task") }
        OutlinedTextField(
            value = targetUsername,
            onValueChange = { targetUsername = it.trim().take(31) },
            label = { Text("Target Instagram username") },
            placeholder = { Text("example_user") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { vm.openProfile(targetUsername, dryRun) },
            enabled = targetUsername.isNotBlank() && status.state !in setOf(AutomationState.OPENING_INSTAGRAM, AutomationState.DETECTING_SCREEN, AutomationState.ENTERING_CREDENTIALS, AutomationState.WAITING_FOR_LOGIN_RESULT, AutomationState.EXECUTING_TASK, AutomationState.SUBMITTING_OTP)
        ) { Text("Open Profile") }
        HorizontalDivider()
        Text("Scroll & Like", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(maxPosts, { maxPosts = it.filter(Char::isDigit).take(2) }, label = { Text("Posts (1–20)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
            OutlinedTextField(maxLikes, { maxLikes = it.filter(Char::isDigit).take(2) }, label = { Text("Likes") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(confirmed, { confirmed = it }); Text("Confirm this limited batch") }
        Button(
            enabled = confirmed && (maxPosts.toIntOrNull() ?: 0) in 1..20 && (maxLikes.toIntOrNull() ?: -1) in 0..(maxPosts.toIntOrNull() ?: 0),
            onClick = { vm.scrollAndLike(maxPosts.toInt(), maxLikes.toInt(), 2_500, dryRun); confirmed = false }
        ) { Text("Run Scroll & Like") }
        OutlinedButton(onClick = vm::stop) { Text("Stop") }
        Button(onClick = vm::emergencyStop, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) { Text("EMERGENCY STOP") }
        HorizontalDivider()
        Text("Batch limits: max 20 posts; Like is verified before continuing. Stop/Emergency Stop cancels immediately.", style = MaterialTheme.typography.bodySmall)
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
private fun rememberAccessibilityEnabled(context: Context): Boolean {
    var enabled by remember { mutableStateOf(false) }
    LifecycleResumeEffect(context) {
        val manager = context.getSystemService(AccessibilityManager::class.java)
        enabled = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.name == InstagramAccessibilityService::class.java.name }
        onPauseOrDispose { }
    }
    return enabled
}
