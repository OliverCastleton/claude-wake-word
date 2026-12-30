package app.wakeword.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wakeword.data.Settings
import app.wakeword.data.SettingsRepository
import app.wakeword.launch.LaunchActivity
import app.wakeword.launch.ClaudeTapService
import app.wakeword.service.ListenerService
import app.wakeword.wake.EngineType
import app.wakeword.wake.PhraseTokenizer
import app.wakeword.wake.hasOpenWakeWordModels
import app.wakeword.watch.CallListener
import app.wakeword.watch.WatchLog
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(repository: SettingsRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val loaded by repository.settings.collectAsStateWithLifecycle(initialValue = null)
    val running by ListenerService.running.collectAsStateWithLifecycle()
    val live by ListenerService.live.collectAsStateWithLifecycle()
    // Bumped on every return to the screen so permission states are read again.
    var checks by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        checks++
        onPauseOrDispose { }
    }
    val settings = loaded ?: return

    fun update(change: (Settings) -> Settings) {
        scope.launch { repository.update(change) }
    }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        checks++
        if (settings.enabled && ListenerService.hasMicPermission(context)) {
            ListenerService.startFromForeground(context)
        }
    }
    val wanted = buildList {
        add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    Scaffold { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Section("Wake Word") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (running) "Running (see the notification)" else "Stopped",
                            Modifier.weight(1f),
                        )
                        Switch(
                            checked = settings.enabled,
                            onCheckedChange = { on ->
                                scope.launch {
                                    repository.update { it.copy(enabled = on) }
                                    if (!on) return@launch
                                    if (ListenerService.hasMicPermission(context)) {
                                        ListenerService.startFromForeground(context)
                                    } else {
                                        permissions.launch(wanted)
                                    }
                                }
                            },
                        )
                    }
                    if (running) {
                        Text(live.text)
                        Text("Mic level ${(live.level * 100).toInt()}%")
                        live.bestScore?.let {
                            val needed = ((1f - settings.sensitivity) * 100).roundToInt()
                            Text("Match ${(it * 100).toInt()}% (needs $needed%)")
                        }
                        Text("Last heard: ${live.lastHeard ?: "not yet"}")
                    }
                    Button(onClick = {
                        context.startActivity(LaunchActivity.intent(context, settings.chooseHaiku))
                    }) { Text("Test: open assistant") }
                }
            }
            item {
                @Suppress("UNUSED_EXPRESSION") checks
                Section("Permissions") { PermissionRows(context) { permissions.launch(wanted) } }
            }
            item {
                Section("Keyword") {
                    for (engine in EngineType.entries) {
                        val usable = engine != EngineType.OPEN_WAKE_WORD || hasOpenWakeWordModels(context)
                        val detail = when {
                            engine == EngineType.PHRASE -> "Type any English phrase below"
                            usable -> "Uses less processing, misfires more"
                            else -> "Not in this build: see the README"
                        }
                        Choice(engine.label, detail, settings.engine == engine, usable) {
                            update { it.copy(engine = engine) }
                        }
                    }
                    if (settings.engine == EngineType.PHRASE) {
                        var phrase by remember(settings.phrase) { mutableStateOf(settings.phrase) }
                        val problem = PhraseTokenizer.problem(phrase)
                        OutlinedTextField(
                            value = phrase,
                            onValueChange = { phrase = it },
                            label = { Text("What you say") },
                            supportingText = { Text(problem ?: "Longer, unusual phrases misfire less") },
                            isError = problem != null,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            enabled = problem == null && phrase.trim() != settings.phrase,
                            onClick = { update { it.copy(phrase = phrase.trim()) } },
                        ) { Text("Use this phrase") }
                    }
                    var sensitivity by remember(settings.sensitivity) { mutableFloatStateOf(settings.sensitivity) }
                    Text("Sensitivity ${(sensitivity * 100).toInt()}%: higher hears you more, and misfires more")
                    Slider(
                        value = sensitivity,
                        onValueChange = { sensitivity = it },
                        onValueChangeFinished = { update { it.copy(sensitivity = sensitivity) } },
                        valueRange = 0.1f..0.9f,
                    )
                }
            }
            item {
                @Suppress("UNUSED_EXPRESSION") checks
                Section("Claude voice call") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Always choose Haiku", Modifier.weight(1f))
                        Switch(
                            checked = settings.chooseHaiku,
                            onCheckedChange = { on -> update { it.copy(chooseHaiku = on) } },
                        )
                    }
                    val problem = ClaudeTapService.problemFile(context).takeIf { it.exists() }?.readText()
                    if (problem != null) {
                        Text("Last attempt failed: ${problem.lineSequence().first()}")
                        OutlinedButton(onClick = {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, problem)
                            context.open(Intent.createChooser(send, "Share details"))
                        }) { Text("Share details") }
                    }
                }
            }
            item {
                Section("Garmin watch") {
                    val log by WatchLog.lines.collectAsStateWithLifecycle()
                    // Keyed on the log and on returning to the screen, so both are fresh enough.
                    val last = remember(log, checks) { WatchLog.lastRequest }
                    Text(
                        if (last == 0L) "The watch has not asked anything yet"
                        else "Watch last heard from ${(System.currentTimeMillis() - last) / 1000} s ago",
                    )
                    for (line in log.takeLast(8)) Text(line, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = {
                        context.getSystemService(ClipboardManager::class.java)
                            .setPrimaryClip(ClipData.newPlainText("Watch log", log.joinToString("\n")))
                    }) { Text("Copy watch log") }
                }
            }
            item {
                Text("Schedule", style = MaterialTheme.typography.titleLarge)
                Text("Local time. An end before the start runs past midnight.")
            }
            items(DayOfWeek.entries.size) { index ->
                val day = DayOfWeek.entries[index]
                DayEditor(
                    day = day,
                    schedule = settings.schedule.day(day),
                    onChange = { changed -> update { it.copy(schedule = it.schedule.with(day, changed)) } },
                    onCopyToAll = {
                        update { current ->
                            val source = current.schedule.day(day)
                            current.copy(
                                schedule = DayOfWeek.entries.fold(current.schedule) { week, d -> week.with(d, source) },
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun Choice(title: String, detail: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
        Column {
            Text(title)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
@SuppressLint("BatteryLife") // Sideloaded personal app; an always-on listener needs the exemption.
private fun PermissionRows(context: Context, request: () -> Unit) {
    val own = Uri.parse("package:${context.packageName}")
    val notifications = context.getSystemService(NotificationManager::class.java)

    PermissionRow("Microphone", ListenerService.hasMicPermission(context), request)
    PermissionRow("Notifications", notifications.areNotificationsEnabled()) {
        context.open(
            Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(SystemSettings.EXTRA_APP_PACKAGE, context.packageName),
        )
    }
    PermissionRow(
        "Ignore battery optimization",
        context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
    ) { context.open(Intent(SystemSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, own)) }
    PermissionRow("Accessibility (needed for voice)", ClaudeTapService.isAllowed(context)) {
        context.open(Intent(SystemSettings.ACTION_ACCESSIBILITY_SETTINGS))
    }
    PermissionRow("Notification access (for the watch)", CallListener.isAllowed(context)) {
        context.open(Intent(SystemSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }
    PermissionRow("Display over other apps", SystemSettings.canDrawOverlays(context)) {
        context.open(Intent(SystemSettings.ACTION_MANAGE_OVERLAY_PERMISSION, own))
    }
}

private fun Context.open(intent: Intent) {
    runCatching { startActivity(intent) }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean, request: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        if (granted) Text("Granted") else TextButton(onClick = request) { Text("Allow") }
    }
}
