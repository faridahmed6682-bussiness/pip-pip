package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.agent.AgentKeySnapshot
import com.example.agent.AgentModelRouter
import com.example.agent.AiProvider
import com.example.agent.RoutingPreference
import com.example.ui.theme.AmethystGlow
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.MintGreen
import com.example.ui.theme.ShieldRed

@Composable
fun AiProvidersScreen(
    config: AgentKeySnapshot,
    testingProvider: AiProvider?,
    testStatus: String?,
    testSucceeded: Boolean?,
    onSaveConfig: (AgentKeySnapshot) -> Unit,
    onClearAllKeys: () -> Unit,
    onTestProvider: (provider: AiProvider, key: String, customModel: String) -> Unit,
    onDismissTestStatus: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var geminiKey by remember(config.geminiKey) { mutableStateOf(config.geminiKey) }
    var groqKey by remember(config.groqKey) { mutableStateOf(config.groqKey) }
    var openRouterKey by remember(config.openRouterKey) { mutableStateOf(config.openRouterKey) }
    var customProxyUrl by remember(config.customProxyUrl) { mutableStateOf(config.customProxyUrl) }
    var routingPref by remember(config.routingPreference) { mutableStateOf(config.routingPreference) }
    var customGeminiModel by remember(config.customGeminiModel) { mutableStateOf(config.customGeminiModel) }
    var customGroqModel by remember(config.customGroqModel) { mutableStateOf(config.customGroqModel) }
    var customOpenRouterModel by remember(config.customOpenRouterModel) { mutableStateOf(config.customOpenRouterModel) }

    val revealed = remember { mutableStateMapOf<AiProvider, Boolean>() }
    val expandedCustomModel = remember { mutableStateMapOf<AiProvider, Boolean>() }
    var showProxySection by remember { mutableStateOf(config.customProxyUrl.isNotBlank()) }
    var showAllModels by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val currentSnapshot = AgentKeySnapshot(
        geminiKey = geminiKey.trim(),
        groqKey = groqKey.trim(),
        openRouterKey = openRouterKey.trim(),
        customProxyUrl = customProxyUrl.trim(),
        routingPreference = routingPref,
        freeModelsOnly = true,
        customGeminiModel = customGeminiModel.trim(),
        customGroqModel = customGroqModel.trim(),
        customOpenRouterModel = customOpenRouterModel.trim()
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("ai_providers_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                    Icon(
                        imageVector = Icons.Default.Key,
                        contentDescription = null,
                        tint = ElectricIndigo,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AI Providers & API Keys",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Text(
                            text = "${config.configuredCount()}/3 keys saved • Fallback active",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Security info banner
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MintGreen.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = MintGreen,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Your keys stay only on this device, encrypted with Android Keystore (AES-GCM). No API keys are embedded in the APK or uploaded to our repo. Requests go directly to Gemini, Groq, and OpenRouter over HTTPS.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Test status feedback
            if (testStatus != null) {
                item {
                    val accent = when (testSucceeded) {
                        true -> MintGreen
                        false -> ShieldRed
                        null -> ElectricIndigo
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = accent.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_test_status_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (testSucceeded == true) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = testStatus,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onDismissTestStatus) {
                                Text("OK")
                            }
                        }
                    }
                }
            }

            // Routing Priority Selector
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = AmethystGlow, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Routing priority", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RoutingPreference.entries.forEach { pref ->
                                FilterChip(
                                    selected = routingPref == pref,
                                    onClick = { routingPref = pref },
                                    label = { Text(pref.label) },
                                    modifier = Modifier.testTag("ai_route_${pref.name.lowercase()}")
                                )
                            }
                        }
                        Text(
                            text = routingPref.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Provider key cards
            item {
                ProviderKeyCard(
                    provider = AiProvider.GEMINI,
                    value = geminiKey,
                    onValueChange = { geminiKey = it },
                    savedMasked = config.maskedKey(AiProvider.GEMINI),
                    isSaved = config.hasKey(AiProvider.GEMINI),
                    revealed = revealed[AiProvider.GEMINI] == true,
                    onToggleReveal = { revealed[AiProvider.GEMINI] = !(revealed[AiProvider.GEMINI] ?: false) },
                    customModel = customGeminiModel,
                    onCustomModelChange = { customGeminiModel = it },
                    showCustomModel = expandedCustomModel[AiProvider.GEMINI] == true,
                    onToggleCustomModel = { expandedCustomModel[AiProvider.GEMINI] = !(expandedCustomModel[AiProvider.GEMINI] ?: false) },
                    testing = testingProvider == AiProvider.GEMINI,
                    defaultModelsNote = "Task models: gemini-3.5-flash-lite (Fast), gemini-hydrogen (Planner), gemini-helium (Vision) + free fallbacks",
                    onTest = { onTestProvider(AiProvider.GEMINI, geminiKey, customGeminiModel) }
                )
            }

            item {
                ProviderKeyCard(
                    provider = AiProvider.GROQ,
                    value = groqKey,
                    onValueChange = { groqKey = it },
                    savedMasked = config.maskedKey(AiProvider.GROQ),
                    isSaved = config.hasKey(AiProvider.GROQ),
                    revealed = revealed[AiProvider.GROQ] == true,
                    onToggleReveal = { revealed[AiProvider.GROQ] = !(revealed[AiProvider.GROQ] ?: false) },
                    customModel = customGroqModel,
                    onCustomModelChange = { customGroqModel = it },
                    showCustomModel = expandedCustomModel[AiProvider.GROQ] == true,
                    onToggleCustomModel = { expandedCustomModel[AiProvider.GROQ] = !(expandedCustomModel[AiProvider.GROQ] ?: false) },
                    testing = testingProvider == AiProvider.GROQ,
                    defaultModelsNote = "Free fallback: llama-3.1-8b-instant, llama-3.3-70b-versatile, qwen3-32b, llama-4-scout (vision)",
                    onTest = { onTestProvider(AiProvider.GROQ, groqKey, customGroqModel) }
                )
            }

            item {
                ProviderKeyCard(
                    provider = AiProvider.OPENROUTER,
                    value = openRouterKey,
                    onValueChange = { openRouterKey = it },
                    savedMasked = config.maskedKey(AiProvider.OPENROUTER),
                    isSaved = config.hasKey(AiProvider.OPENROUTER),
                    revealed = revealed[AiProvider.OPENROUTER] == true,
                    onToggleReveal = { revealed[AiProvider.OPENROUTER] = !(revealed[AiProvider.OPENROUTER] ?: false) },
                    customModel = customOpenRouterModel,
                    onCustomModelChange = { customOpenRouterModel = it },
                    showCustomModel = expandedCustomModel[AiProvider.OPENROUTER] == true,
                    onToggleCustomModel = { expandedCustomModel[AiProvider.OPENROUTER] = !(expandedCustomModel[AiProvider.OPENROUTER] ?: false) },
                    testing = testingProvider == AiProvider.OPENROUTER,
                    defaultModelsNote = "Free fallback: openrouter/free, gemma-3-27b:free, llama-3.3-70b:free, qwen3-next-80b:free, mistral-small-3.1:free",
                    onTest = { onTestProvider(AiProvider.OPENROUTER, openRouterKey, customOpenRouterModel) }
                )
            }

            // Action Buttons (Save + Clear)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onSaveConfig(currentSnapshot) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("ai_save_keys_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Keys Securely")
                    }
                    OutlinedButton(
                        onClick = { showClearConfirm = true },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("ai_clear_keys_button")
                    ) {
                        Icon(Icons.Default.DeleteForever, contentDescription = "Clear all keys", modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Task-Based Model Fallback Map
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Task-based routing & fallback chain",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        TaskChainRow(
                            task = "Fast Navigator (click / type / scroll)",
                            chain = "gemini-3.5-flash-lite → 2.5-flash-lite → Groq 8B/70B → OpenRouter :free"
                        )
                        HorizontalDivider()
                        TaskChainRow(
                            task = "Planner / Reasoning (step 1 & goals)",
                            chain = "gemini-hydrogen → gemini-helium → 2.5-flash → Groq 70B/Qwen3 → OpenRouter :free"
                        )
                        HorizontalDivider()
                        TaskChainRow(
                            task = "Vision / Screenshot (Set-of-Marks)",
                            chain = "gemini-helium → gemini-hydrogen → 2.5-flash → Groq Llama 4 Scout → OpenRouter :free"
                        )

                        HorizontalDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { showAllModels = !showAllModels },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "View all included free fallback models",
                                style = MaterialTheme.typography.labelLarge,
                                color = ElectricIndigo
                            )
                            Icon(
                                imageVector = if (showAllModels) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (showAllModels) "Collapse models" else "Expand models"
                            )
                        }

                        AnimatedVisibility(visible = showAllModels) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                AgentModelRouter.allFreeModelsSummary().forEach { (provider, models) ->
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = provider.label,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = models.joinToString("\n") { "• $it" },
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Optional Self-Hosted Proxy Fallback
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { showProxySection = !showProxySection },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Optional proxy fallback", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Used only if direct keys are missing or fail.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = if (showProxySection) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = if (showProxySection) "Hide proxy setting" else "Show proxy setting"
                            )
                        }
                        AnimatedVisibility(visible = showProxySection) {
                            OutlinedTextField(
                                value = customProxyUrl,
                                onValueChange = { customProxyUrl = it },
                                label = { Text("Custom HTTPS endpoint") },
                                placeholder = { Text("https://your-proxy.example/agent") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp)
                                    .testTag("ai_proxy_url_input")
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear all saved AI keys?") },
            text = { Text("This permanently deletes your Gemini, Groq, and OpenRouter keys from encrypted device storage.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        geminiKey = ""
                        groqKey = ""
                        openRouterKey = ""
                        customProxyUrl = ""
                        customGeminiModel = ""
                        customGroqModel = ""
                        customOpenRouterModel = ""
                        onClearAllKeys()
                    }
                ) { Text("Clear", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ProviderKeyCard(
    provider: AiProvider,
    value: String,
    onValueChange: (String) -> Unit,
    savedMasked: String,
    isSaved: Boolean,
    revealed: Boolean,
    onToggleReveal: () -> Unit,
    customModel: String,
    onCustomModelChange: (String) -> Unit,
    showCustomModel: Boolean,
    onToggleCustomModel: () -> Unit,
    testing: Boolean,
    defaultModelsNote: String,
    onTest: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(
            width = 1.dp,
            color = if (isSaved) MintGreen.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = provider.label,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSaved) MintGreen.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = if (isSaved) "Saved · $savedMasked" else "Not set",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSaved) MintGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                placeholder = { Text(provider.keyHint, style = MaterialTheme.typography.bodySmall) },
                singleLine = true,
                visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(
                        onClick = onToggleReveal,
                        modifier = Modifier.testTag("ai_reveal_${provider.id}")
                    ) {
                        Icon(
                            imageVector = if (revealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (revealed) "Hide key" else "Show key"
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_key_input_${provider.id}")
            )

            Text(
                text = defaultModelsNote,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onToggleCustomModel,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (showCustomModel) "Hide override" else "Custom model")
                }

                OutlinedButton(
                    onClick = onTest,
                    enabled = !testing && value.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("ai_test_${provider.id}")
                ) {
                    if (testing) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (testing) "Testing…" else "Test")
                }
            }

            AnimatedVisibility(visible = showCustomModel) {
                OutlinedTextField(
                    value = customModel,
                    onValueChange = onCustomModelChange,
                    label = { Text("Preferred ${provider.label} model (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ai_model_override_${provider.id}")
                )
            }
        }
    }
}

@Composable
private fun TaskChainRow(task: String, chain: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = task,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = chain,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
