package com.example.voiceflow.ui.onboarding

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.voiceflow.domain.model.LlmProvider
import com.example.voiceflow.service.OverlayForegroundService
import com.example.voiceflow.service.TextInjectionAccessibilityService
import com.example.voiceflow.ui.overlay.CloverShape
import com.example.voiceflow.ui.settings.PillShape
import com.example.voiceflow.ui.settings.SettingsGroup
import com.example.voiceflow.ui.settings.SettingsUiState
import com.example.voiceflow.ui.settings.SettingsViewModel
import com.example.voiceflow.ui.settings.TestState
import com.example.voiceflow.ui.settings.cardColor
import com.example.voiceflow.util.Permissions
import com.example.voiceflow.util.findActivity
import com.example.voiceflow.util.startActivitySafely

private val SuccessGreen = Color(0xFF1E9E5A)

@Composable
private fun StepHeader(title: String, body: String) {
    Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// --- Step 1: how it works ---

@Composable
internal fun HowItWorksStep() {
    StepHeader("Speak naturally, drop clean text", "A floating mic for any app. Talk, and punctuated text lands in the field you're typing in.")
    DictationDemo(Modifier.fillMaxWidth())
    Text(
        "While recording, tap ✕ to cancel, or drag the bar to move it out of the way.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp),
    )
}

// --- Step 2: permissions ---

@Composable
internal fun PermissionsStep(state: SettingsUiState, onRefresh: () -> Unit) {
    val context = LocalContext.current
    val permissions = state.permissions
    var micAsked by rememberSaveable { mutableStateOf(false) }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onRefresh() }

    StepHeader(
        "Allow three things",
        "Your audio goes only to Groq, and the transcript to the AI provider you choose for cleanup. No analytics.",
    )
    SettingsGroup {
        item {
            PermissionItem(Icons.Outlined.Mic, "Microphone", "Records only between tapping the mic and ✓ or ✕.", permissions.microphone) {
                val activity = context.findActivity()
                // After "don't ask again" the system dialog no longer appears: open App info instead.
                val blocked = micAsked && activity != null &&
                    !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
                if (blocked) {
                    context.startActivitySafely(Permissions.appDetailsIntent(context))
                } else {
                    micAsked = true
                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
        item {
            PermissionItem(
                Icons.Outlined.Layers,
                "Display over other apps",
                "Shows the floating mic on top of the app you're using.",
                permissions.overlay,
            ) { context.startActivitySafely(Permissions.overlaySettingsIntent(context)) }
        }
        item {
            PermissionItem(
                Icons.Outlined.AccessibilityNew,
                "Accessibility service",
                "Finds the text field you're in and inserts your text. Screen content is never stored or sent.",
                permissions.accessibility,
            ) { context.startActivitySafely(Permissions.accessibilitySettingsIntent()) }
        }
    }
    AnimatedVisibility(visible = !permissions.accessibility, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Column(Modifier.padding(horizontal = 4.dp)) {
            Text(
                "In Accessibility, choose “MurmurDrop text input” and turn it on." +
                    if (Permissions.notificationsRequired) " If it's greyed out, open App info → ⋮ → Allow restricted settings." else "",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (Permissions.notificationsRequired) {
                TextButton(onClick = { context.startActivitySafely(Permissions.appDetailsIntent(context)) }) { Text("Open App info") }
            }
        }
    }
}

@Composable
private fun PermissionItem(icon: ImageVector, title: String, why: String, granted: Boolean, onAllow: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 88.dp).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(why, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        AnimatedContent(
            targetState = granted,
            transitionSpec = {
                val pop = spring<Float>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow)
                (fadeIn() + scaleIn(pop, initialScale = 0.4f)) togetherWith (fadeOut(tween(90)) + scaleOut(tween(90)))
            },
            contentAlignment = Alignment.Center,
            label = "granted",
        ) { ok -> if (ok) GreenCheck("$title allowed") else FilledTonalButton(onClick = onAllow) { Text("Allow") } }
    }
}

@Composable
private fun GreenCheck(description: String) {
    Box(Modifier.size(40.dp).background(SuccessGreen, CloverShape), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Check, contentDescription = description, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

// --- Step 3: API key ---

private class KeyGuide(val console: String, val url: String, val create: String)

private fun guideFor(provider: LlmProvider) = when (provider) {
    LlmProvider.GROQ -> KeyGuide("console.groq.com", "https://console.groq.com/keys", "Sign in, then tap “Create API Key” and copy it")
    LlmProvider.GEMINI -> KeyGuide("aistudio.google.com", "https://aistudio.google.com/apikey", "Sign in, then tap “Create API key” and copy it")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ApiKeyStep(state: SettingsUiState, viewModel: SettingsViewModel) {
    var provider by rememberSaveable { mutableStateOf(LlmProvider.GROQ) }
    val guide = guideFor(provider)
    val uriHandler = LocalUriHandler.current

    StepHeader(
        "Add a free API key",
        "Groq is required: it turns speech into text and can clean it up too. Gemini is an optional alternative for cleanup.",
    )
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        LlmProvider.entries.forEachIndexed { index, option ->
            SegmentedButton(
                selected = option == provider,
                onClick = { provider = option },
                shape = SegmentedButtonDefaults.itemShape(index, LlmProvider.entries.size),
            ) { Text(if (option == LlmProvider.GROQ) "Groq" else "Gemini (optional)") }
        }
    }
    Surface(shape = PillShape, color = cardColor(), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            GuideLine(1, "Open the console", guide.console) {
                FilledTonalButton(onClick = { runCatching { uriHandler.openUri(guide.url) } }) {
                    Text("Open")
                    Spacer(Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
            GuideLine(2, "Create an API key", guide.create)
            GuideLine(3, "Paste it below", "Stored encrypted on this phone")
            when (provider) {
                LlmProvider.GROQ -> KeyInput("Groq", state.groqKey, state.groqTest, viewModel::onGroqKeyChange, viewModel::testGroq)
                LlmProvider.GEMINI -> KeyInput("Gemini", state.geminiKey, state.geminiTest, viewModel::onGeminiKeyChange, viewModel::testGemini)
            }
        }
    }
    if (provider == LlmProvider.GEMINI) {
        Text(
            "To clean up with Gemini, choose it later in Settings → Text cleanup. You still need a Groq key for speech.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}

@Composable
private fun GuideLine(number: Int, title: String, body: String, trailing: (@Composable () -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).background(colors.primaryContainer, CloverShape), contentAlignment = Alignment.Center) {
            Text("$number", style = MaterialTheme.typography.titleMedium, color = colors.onPrimaryContainer)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyInput(name: String, value: String, test: TestState, onChange: (String) -> Unit, onTest: () -> Unit) {
    val context = LocalContext.current
    var visible by remember(name) { mutableStateOf(false) }
    var pasteProblem by remember(name) { mutableStateOf<String?>(null) }
    val problem = pasteProblem ?: (test as? TestState.Failed)?.message

    OutlinedTextField(
        value = value,
        onValueChange = {
            pasteProblem = null
            onChange(it)
        },
        modifier = Modifier.fillMaxWidth(),
        label = { Text("$name API key") },
        singleLine = true,
        shape = MaterialTheme.shapes.large,
        isError = problem != null,
        supportingText = when {
            problem != null -> ({ Text(problem) })
            test == TestState.Success -> ({ Text("Connected", color = SuccessGreen) })
            else -> null
        },
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = if (visible) "Hide key" else "Show key",
                )
            }
        },
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onClick = {
            val text = context.clipboardText()
            // A key is one unbroken token; anything else was copied by mistake.
            if (text.length < 20 || text.any { it.isWhitespace() }) {
                pasteProblem = if (text.isEmpty()) "The clipboard is empty" else "That doesn't look like an API key"
            } else {
                pasteProblem = null
                onChange(text)
            }
        }) {
            Icon(Icons.Outlined.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Paste from clipboard")
        }
        OutlinedButton(onClick = onTest, enabled = value.isNotBlank() && test != TestState.Running) {
            Text(if (test == TestState.Running) "Testing…" else "Test")
        }
    }
}

private fun Context.clipboardText(): String =
    getSystemService(ClipboardManager::class.java)?.primaryClip
        ?.takeIf { it.itemCount > 0 }
        ?.getItemAt(0)?.text?.toString()?.trim().orEmpty()

// --- Step 4: try it ---

@Composable
internal fun ColumnScope.TryItStep(state: SettingsUiState, onGoTo: (Int) -> Unit) {
    val context = LocalContext.current
    val running by OverlayForegroundService.running.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    val canStart = state.permissions.microphone && state.permissions.overlay
    val keyMissing = state.missingSteps.any { it.endsWith("API key") }
    val permissionMissing = !canStart || !state.permissions.accessibility

    // Dictation normally ignores MurmurDrop's own screens; this field is the exception.
    DisposableEffect(Unit) {
        TextInjectionAccessibilityService.practiceFieldVisible = true
        onDispose { TextInjectionAccessibilityService.practiceFieldVisible = false }
    }

    StepHeader("Try it right here", "Tap the field below, tap the floating mic, say a sentence, then tap ✓.")
    AnimatedVisibility(visible = permissionMissing || keyMissing) {
        Surface(
            shape = PillShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Text("Still needed: " + state.missingSteps.joinToString(", "), style = MaterialTheme.typography.bodyMedium)
                Row {
                    if (permissionMissing) TextButton(onClick = { onGoTo(STEP_PERMISSIONS) }) { Text("Permissions") }
                    if (keyMissing) TextButton(onClick = { onGoTo(STEP_KEY) }) { Text("API key") }
                }
            }
        }
    }
    Surface(shape = PillShape, color = cardColor(), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Floating mic", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (running) "On, at the edge of your screen" else "Turn it on to start dictating",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            if (running) {
                GreenCheck("Floating mic is on")
            } else {
                Button(onClick = { OverlayForegroundService.start(context) }, enabled = canStart) { Text("Turn on") }
            }
        }
    }
    // The hint is a caption above the field, not a placeholder inside it.
    Text("Your practice field", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Practice field" },
        shape = MaterialTheme.shapes.extraLarge,
        minLines = 3,
        maxLines = 6,
    )
    AnimatedVisibility(visible = text.isNotBlank(), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = SuccessGreen)
            Spacer(Modifier.width(10.dp))
            Text(
                "That's all there is to it. It works the same in your other apps.",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { text = "" }) { Text("Clear") }
        }
    }
}
