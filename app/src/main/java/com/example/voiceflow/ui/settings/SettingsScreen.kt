@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.example.voiceflow.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.voiceflow.domain.model.CleanupPreset
import com.example.voiceflow.domain.model.LlmProvider
import com.example.voiceflow.domain.model.SttModel
import com.example.voiceflow.domain.model.parseVocabulary
import com.example.voiceflow.service.OverlayForegroundService
import com.example.voiceflow.util.findActivity

@Composable
fun SettingsScreen(
    onOpenGuide: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val usage by viewModel.usage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val overlayRunning by OverlayForegroundService.running.collectAsStateWithLifecycle()

    // Overlay / accessibility are granted in system Settings: re-check whenever we come back.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshPermissions()
        onPauseOrDispose { }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(pageColor()),
    ) {
        if (state.loading) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
            return@Box
        }
        val canStart = state.permissions.microphone && state.permissions.overlay
        val toggleService = { enable: Boolean ->
            if (enable) OverlayForegroundService.start(context) else OverlayForegroundService.stop(context)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
        ) {
            Header(onClose = { context.findActivity()?.finish() })

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                HeroCard(
                    running = overlayRunning,
                    canStart = canStart,
                    missingSteps = state.missingSteps,
                    onToggle = toggleService,
                )
                if (state.missingSteps.isNotEmpty()) SetupNotice(state.missingSteps)
                UsageCard(usage)

                PermissionsGroup(
                    permissions = state.permissions,
                    serviceRunning = overlayRunning,
                    canStartService = canStart,
                    onServiceToggle = toggleService,
                    onPermissionResult = viewModel::refreshPermissions,
                )

                SettingsGroup(title = "API keys") {
                    item {
                    ApiKeyRow(
                        title = "Groq",
                        required = true,
                        purpose = if (state.settings.llmProvider == LlmProvider.GROQ) "speech-to-text and cleanup" else "speech-to-text",
                        value = state.groqKey,
                        onValueChange = viewModel::onGroqKeyChange,
                        testState = state.groqTest,
                        onTest = viewModel::testGroq,
                        getKeyUrl = "https://console.groq.com/keys",
                    )
                    }
                    item {
                    ApiKeyRow(
                        title = "Gemini",
                        required = state.settings.llmProvider == LlmProvider.GEMINI,
                        purpose = if (state.settings.llmProvider == LlmProvider.GEMINI) "text cleanup" else "optional, for Gemini cleanup",
                        value = state.geminiKey,
                        onValueChange = viewModel::onGeminiKeyChange,
                        testState = state.geminiTest,
                        onTest = viewModel::testGemini,
                        getKeyUrl = "https://aistudio.google.com/apikey",
                    )
                    }
                }

                SettingsGroup(title = "Speech & cleanup") {
                    item { TranscriptionRow(state.settings.sttModel, viewModel::onSttModelSelected) }
                    item {
                        CleanupModelRow(
                            provider = state.settings.llmProvider,
                            onProviderSelected = viewModel::onProviderSelected,
                            model = state.modelDraft,
                            availableModels = state.availableModels[state.settings.llmProvider],
                            onModelChange = viewModel::onModelChange,
                        )
                    }
                    item { CleanupStyleRow(state.settings.cleanupPreset, viewModel::onPresetSelected) }
                }

                SettingsGroup(title = "Writing") {
                    item {
                        Column {
                            LoudCapsRows(
                                enabled = state.settings.loudCapsEnabled,
                                onEnabledChange = viewModel::onLoudCapsChange,
                                sensitivity = state.loudSensitivityDraft,
                                onSensitivityChange = viewModel::onLoudSensitivityChange,
                            )
                        }
                    }
                    item { VocabularyRow(state.vocabularyDraft, viewModel::onVocabularyChange) }
                }

                OverlayGroup(state.settings.accentColor, viewModel::onAccentSelected)

                SettingsGroup(title = "Help") {
                    item {
                        SettingsRow(
                            icon = Icons.Outlined.School,
                            title = "How it works / Setup guide",
                            subtitle = "Replay the demo, setup and practice field",
                            onClick = onOpenGuide,
                        )
                    }
                }

                Text(
                    text = "MurmurDrop ${com.example.voiceflow.BUILD_LABEL}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 24.dp),
                )
            }
        }
    }
}

/** Account-sheet style header: circular close on the left, centered title. */
@Composable
private fun Header(onClose: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(64.dp)) {
        IconButton(
            onClick = onClose,
            colors = IconButtonDefaults.iconButtonColors(containerColor = cardColor()),
            modifier = Modifier.align(Alignment.CenterStart).size(40.dp),
        ) {
            Icon(Icons.Outlined.Close, contentDescription = "Close", modifier = Modifier.size(20.dp))
        }
        Text(
            text = "MurmurDrop",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

/** The "account" card: what the app is doing right now, with its main switch. */
@Composable
private fun HeroCard(running: Boolean, canStart: Boolean, missingSteps: List<String>, onToggle: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = PillShape, color = cardColor(), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 76.dp)
                .toggleable(value = running, enabled = running || canStart, role = Role.Switch, onValueChange = onToggle)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(48.dp)
                    .background(if (running) colors.primary else colors.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Mic,
                    contentDescription = null,
                    tint = if (running) colors.onPrimary else colors.onSecondaryContainer,
                    modifier = Modifier.size(26.dp),
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text("Floating mic", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                val n = missingSteps.size
                Text(
                    text = when {
                        !canStart -> "Allow Microphone and Display over other apps"
                        n > 0 -> (if (running) "On" else "Off") + " · $n setup step${if (n == 1) "" else "s"} left"
                        running -> "On · ready to dictate"
                        else -> "Off · ready to dictate"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = running, onCheckedChange = null, enabled = running || canStart)
        }
    }
}

@Composable
private fun SetupNotice(missingSteps: List<String>) {
    Surface(
        shape = PillShape,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = RowPadding, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.ErrorOutline, contentDescription = null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(18.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Finish setup", style = MaterialTheme.typography.bodyLarge)
                Text("Still needed: " + missingSteps.joinToString(", "), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun ApiKeyRow(
    title: String,
    required: Boolean,
    purpose: String,
    value: String,
    onValueChange: (String) -> Unit,
    testState: TestState,
    onTest: () -> Unit,
    getKeyUrl: String,
) {
    var expanded by rememberSaveable { mutableStateOf(value.isBlank() && required) }
    var visible by rememberSaveable { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    val colors = MaterialTheme.colorScheme

    val masked = "••••${value.trim().takeLast(4)}"
    val status = when {
        testState is TestState.Failed -> testState.message
        testState == TestState.Running -> "Testing…"
        testState == TestState.Success -> "$masked · Connected"
        value.isBlank() -> if (required) "Not set · required for $purpose" else "Not set · $purpose"
        else -> "$masked · $purpose"
    }
    ExpandableRow(
        icon = Icons.Outlined.Key,
        title = title,
        subtitle = status,
        subtitleColor = if (testState is TestState.Failed || (value.isBlank() && required)) colors.error else colors.onSurfaceVariant,
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("$title API key") },
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        imageVector = if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (visible) "Hide key" else "Show key",
                    )
                }
            },
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { uriHandler.openUri(getKeyUrl) }) {
                Text("Get a key")
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.weight(1f))
            FilledTonalButton(onClick = onTest, enabled = testState != TestState.Running && value.isNotBlank()) {
                if (testState == TestState.Running) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                }
                Text("Test")
            }
        }
    }
}

@Composable
private fun TranscriptionRow(sttModel: SttModel, onSelected: (SttModel) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    ExpandableRow(
        icon = Icons.Outlined.GraphicEq,
        title = "Transcription",
        subtitle = "Groq Whisper · ${sttModel.label}",
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SttModel.entries.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option == sttModel,
                    onClick = { onSelected(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, SttModel.entries.size),
                ) { Text(option.label) }
            }
        }
        Text(sttModel.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CleanupModelRow(
    provider: LlmProvider,
    onProviderSelected: (LlmProvider) -> Unit,
    model: String,
    availableModels: List<String>?,
    onModelChange: (String) -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    ExpandableRow(
        icon = Icons.Outlined.AutoAwesome,
        title = "Text cleanup",
        subtitle = "${provider.label} · ${model.ifBlank { provider.defaultModel }}",
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            LlmProvider.entries.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = option == provider,
                    onClick = { onProviderSelected(option) },
                    shape = SegmentedButtonDefaults.itemShape(index, LlmProvider.entries.size),
                ) { Text(option.label) }
            }
        }
        ModelDropdownField(
            value = model,
            // Live list from the provider when loaded (suggested ones first), else our defaults.
            suggestions = availableModels
                ?.let { live -> provider.suggestedModels.filter { it in live } + live.filterNot { it in provider.suggestedModels } }
                ?: provider.suggestedModels,
            supporting = when {
                availableModels == null ->
                    "Pick one or type any model ID. Test the key to load the models it can use."
                model.trim() in availableModels || model.trim().endsWith("-latest") ->
                    "${availableModels.size} models available for this key"
                else -> "Not in this key's model list. Pick another, or it will be replaced automatically"
            },
            isWarning = availableModels != null && model.trim() !in availableModels && !model.trim().endsWith("-latest"),
            onValueChange = onModelChange,
        )
    }
}

/** Editable dropdown: pick a suggested model or type any model id the provider supports. */
@Composable
private fun ModelDropdownField(
    value: String,
    suggestions: List<String>,
    supporting: String,
    isWarning: Boolean,
    onValueChange: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryEditable),
            label = { Text("Model") },
            supportingText = { Text(supporting) },
            isError = isWarning,
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
            trailingIcon = {
                ExposedDropdownMenuDefaults.TrailingIcon(
                    expanded = expanded,
                    modifier = Modifier.menuAnchor(MenuAnchorType.SecondaryEditable),
                )
            },
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            suggestions.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = {
                        onValueChange(option)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

@Composable
private fun CleanupStyleRow(selected: CleanupPreset, onSelect: (CleanupPreset) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    ExpandableRow(
        icon = Icons.Outlined.EditNote,
        title = "Cleanup style",
        subtitle = selected.label,
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        Column(Modifier.selectableGroup()) {
            CleanupPreset.entries.forEach { preset ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .selectable(selected = preset == selected, onClick = { onSelect(preset) }, role = Role.RadioButton)
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = preset == selected, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(preset.label, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            preset.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VocabularyRow(value: String, onValueChange: (String) -> Unit) {
    val terms = remember(value) { parseVocabulary(value) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    ExpandableRow(
        icon = Icons.AutoMirrored.Outlined.MenuBook,
        title = "Custom vocabulary",
        subtitle = if (terms.isEmpty()) "Names and terms to spell right" else "${terms.size} term${if (terms.size == 1) "" else "s"} · " + terms.take(3).joinToString(", ") + if (terms.size > 3) "…" else "",
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Names, terms, projects") },
            placeholder = { Text("Kotlin, Jetpack Compose, Groq, Kubernetes") },
            shape = MaterialTheme.shapes.large,
            supportingText = {
                Text(
                    if (value.length > VOCAB_WHISPER_SOFT_LIMIT) {
                        "Long list: Whisper only reads roughly the first 200 words; the cleanup step still gets all terms."
                    } else {
                        "Comma-separated. Helps Whisper spell proper nouns and keeps them intact during cleanup."
                    },
                )
            },
            minLines = 3,
            maxLines = 8,
        )
        if (terms.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                terms.forEach { term -> SuggestionChip(onClick = {}, label = { Text(term) }) }
            }
        }
    }
}

private const val VOCAB_WHISPER_SOFT_LIMIT = 800
