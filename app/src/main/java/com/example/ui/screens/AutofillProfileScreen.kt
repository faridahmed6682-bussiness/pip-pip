package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.agent.AgentAutofillLogic
import com.example.agent.AutofillProfile
import com.example.agent.ProtectedVaultEntry
import com.example.ui.theme.SafeGreen

@Composable
fun AutofillProfileScreen(
    profile: AutofillProfile,
    onSaveProfile: (AutofillProfile) -> Unit,
    onClearProfile: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var fullName by remember(profile.fullName) { mutableStateOf(profile.fullName) }
    var email by remember(profile.email) { mutableStateOf(profile.email) }
    var phone by remember(profile.phone) { mutableStateOf(profile.phone) }
    var address by remember(profile.address) { mutableStateOf(profile.address) }
    var city by remember(profile.city) { mutableStateOf(profile.city) }
    var postalCode by remember(profile.postalCode) { mutableStateOf(profile.postalCode) }
    var country by remember(profile.country) { mutableStateOf(profile.country) }
    var education by remember(profile.education) { mutableStateOf(profile.education) }
    var skills by remember(profile.skills) { mutableStateOf(profile.skills) }
    var portfolioUrl by remember(profile.portfolioUrl) { mutableStateOf(profile.portfolioUrl) }
    var bio by remember(profile.bio) { mutableStateOf(profile.bio) }
    var shareWithAgent by remember(profile.shareWithAgent) { mutableStateOf(profile.shareWithAgent) }
    var vaultEntries by remember(profile.vaultEntries) { mutableStateOf(profile.vaultEntries) }
    var revealedIds by remember { mutableStateOf(emptySet<String>()) }
    var showAddVaultDialog by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val draft = AutofillProfile(
        fullName = fullName,
        email = email,
        phone = phone,
        address = address,
        city = city,
        postalCode = postalCode,
        country = country,
        education = education,
        skills = skills,
        portfolioUrl = portfolioUrl,
        bio = bio,
        shareWithAgent = shareWithAgent,
        vaultEntries = vaultEntries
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("autofill_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Settings")
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Default.Badge,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text("Autofill Profile Vault", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = "${draft.filledFieldCount()} non-sensitive fields ready",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(0.8.dp, SafeGreen.copy(alpha = 0.45f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Default.Security,
                            contentDescription = null,
                            tint = SafeGreen,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Encrypted on-device (AES-GCM)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = SafeGreen
                            )
                            Text(
                                text = "Passwords, OTPs, PINs, and payment cards are NEVER stored or sent to AI. Protected IDs below use domain-scoped {{VAULT:...}} placeholders so AI never sees raw values.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Share with Agent on forms", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = "Lets Pip Pip Agent fill registration or job forms automatically in 1 batch.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = shareWithAgent,
                            onCheckedChange = { shareWithAgent = it },
                            modifier = Modifier.testTag("autofill_share_switch")
                        )
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Contact & identity",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedTextField(
                            value = fullName,
                            onValueChange = { fullName = it },
                            label = { Text("Full name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("autofill_name_input")
                        )
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Email") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("autofill_email_input")
                        )
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            label = { Text("Phone number") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("autofill_phone_input")
                        )
                        OutlinedTextField(
                            value = address,
                            onValueChange = { address = it },
                            label = { Text("Street address") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = city,
                                onValueChange = { city = it },
                                label = { Text("City") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = postalCode,
                                onValueChange = { postalCode = it },
                                label = { Text("Postal code") },
                                singleLine = true,
                                modifier = Modifier.weight(0.75f)
                            )
                        }
                        OutlinedTextField(
                            value = country,
                            onValueChange = { country = it },
                            label = { Text("Country") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Job & portfolio details",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedTextField(
                            value = education,
                            onValueChange = { education = it },
                            label = { Text("Education / Degree") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = skills,
                            onValueChange = { skills = it },
                            label = { Text("Skills (comma-separated)") },
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = portfolioUrl,
                            onValueChange = { portfolioUrl = it },
                            label = { Text("Portfolio / LinkedIn / GitHub URL") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = bio,
                            onValueChange = { bio = it },
                            label = { Text("Short bio / cover summary") },
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("autofill_vault_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(
                                        text = "Protected {{VAULT:...}} Placeholders",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "LLM sees only {{VAULT:key}} on approved domains; real numbers inject locally.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { showAddVaultDialog = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("autofill_add_vault_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add")
                            }
                        }

                        if (vaultEntries.isEmpty()) {
                            Text(
                                text = "No domain-scoped entries yet (e.g. NID or Passport restricted to gov.bd).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            vaultEntries.forEachIndexed { idx, entry ->
                                if (idx > 0) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                }
                                val revealed = entry.id in revealedIds
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = entry.placeholder,
                                                    style = MaterialTheme.typography.labelLarge.copy(
                                                        fontFamily = FontFamily.Monospace,
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = SafeGreen
                                                )
                                                Text(
                                                    text = "${entry.label} • ${if (revealed) entry.value else entry.maskedValue()}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                IconButton(
                                                    onClick = {
                                                        revealedIds = if (revealed) revealedIds - entry.id else revealedIds + entry.id
                                                    },
                                                    modifier = Modifier.testTag("vault_reveal_${entry.key}")
                                                ) {
                                                    Icon(
                                                        imageVector = if (revealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                        contentDescription = if (revealed) "Hide secret value" else "Show secret value",
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                Switch(
                                                    checked = entry.enabled,
                                                    onCheckedChange = { checked ->
                                                        vaultEntries = vaultEntries.map {
                                                            if (it.id == entry.id) it.copy(enabled = checked) else it
                                                        }
                                                    },
                                                    modifier = Modifier.testTag("vault_toggle_${entry.key}")
                                                )
                                                IconButton(
                                                    onClick = {
                                                        vaultEntries = vaultEntries.filterNot { it.id == entry.id }
                                                        revealedIds = revealedIds - entry.id
                                                    },
                                                    modifier = Modifier.testTag("vault_delete_${entry.key}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Delete,
                                                        contentDescription = "Delete vault entry ${entry.label}",
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = if (entry.allowedDomains.isEmpty()) {
                                                "Domains: None (blocked everywhere)"
                                            } else {
                                                "Domains: ${entry.allowedDomains.joinToString(", ")}"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("autofill_vault_card")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(
                                        text = "Protected {{VAULT:...}} Placeholders",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "LLM sees only {{VAULT:key}} on approved domains; real numbers inject locally.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { showAddVaultDialog = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("autofill_add_vault_button")
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add")
                            }
                        }

                        if (vaultEntries.isEmpty()) {
                            Text(
                                text = "No domain-scoped entries yet (e.g. NID or Passport restricted to gov.bd).",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            vaultEntries.forEachIndexed { idx, entry ->
                                if (idx > 0) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                }
                                val revealed = entry.id in revealedIds
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = entry.placeholder,
                                                    style = MaterialTheme.typography.labelLarge.copy(
                                                        fontFamily = FontFamily.Monospace,
                                                        fontWeight = FontWeight.SemiBold
                                                    ),
                                                    color = SafeGreen
                                                )
                                                Text(
                                                    text = "${entry.label} • ${if (revealed) entry.value else entry.maskedValue()}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                IconButton(
                                                    onClick = {
                                                        revealedIds = if (revealed) revealedIds - entry.id else revealedIds + entry.id
                                                    },
                                                    modifier = Modifier.testTag("vault_reveal_${entry.key}")
                                                ) {
                                                    Icon(
                                                        imageVector = if (revealed) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                        contentDescription = if (revealed) "Hide secret value" else "Show secret value",
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                                Switch(
                                                    checked = entry.enabled,
                                                    onCheckedChange = { checked ->
                                                        vaultEntries = vaultEntries.map {
                                                            if (it.id == entry.id) it.copy(enabled = checked) else it
                                                        }
                                                    },
                                                    modifier = Modifier.testTag("vault_toggle_${entry.key}")
                                                )
                                                IconButton(
                                                    onClick = {
                                                        vaultEntries = vaultEntries.filterNot { it.id == entry.id }
                                                        revealedIds = revealedIds - entry.id
                                                    },
                                                    modifier = Modifier.testTag("vault_delete_${entry.key}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Delete,
                                                        contentDescription = "Delete vault entry ${entry.label}",
                                                        tint = MaterialTheme.colorScheme.error,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = if (entry.allowedDomains.isEmpty()) {
                                                "Domains: None (blocked everywhere)"
                                            } else {
                                                "Domains: ${entry.allowedDomains.joinToString(", ")}"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { showClearConfirm = true },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.weight(0.42f).testTag("autofill_clear_button")
                    ) {
                        Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear")
                    }
                    Button(
                        onClick = { onSaveProfile(draft) },
                        modifier = Modifier.weight(0.58f).testTag("autofill_save_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Profile")
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear Autofill Profile?") },
            text = { Text("This permanently deletes all saved contact and job-form fields from encrypted storage.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        fullName = ""
                        email = ""
                        phone = ""
                        address = ""
                        city = ""
                        postalCode = ""
                        country = ""
                        education = ""
                        skills = ""
                        portfolioUrl = ""
                        bio = ""
                        vaultEntries = emptyList()
                        revealedIds = emptySet()
                        onClearProfile()
                    }
                ) { Text("Clear", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showAddVaultDialog) {
        AddProtectedVaultEntryDialog(
            onDismiss = { showAddVaultDialog = false },
            onAdd = { newEntry ->
                vaultEntries = (vaultEntries.filterNot { it.key.equals(newEntry.key, ignoreCase = true) } + newEntry)
                showAddVaultDialog = false
            }
        )
    }
}

@Composable
private fun AddProtectedVaultEntryDialog(
    onDismiss: () -> Unit,
    onAdd: (ProtectedVaultEntry) -> Unit
) {
    var keyText by remember { mutableStateOf("nid") }
    var labelText by remember { mutableStateOf("National ID (NID)") }
    var valueText by remember { mutableStateOf("") }
    var domainsText by remember { mutableStateOf("") }
    var showSecret by remember { mutableStateOf(false) }

    val normalizedKey = AgentAutofillLogic.normalizeVaultKey(keyText)
    val parsedDomains = AgentAutofillLogic.normalizeDomainList(domainsText)
    val canAdd = normalizedKey.isNotBlank() && valueText.isNotBlank() && parsedDomains.isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add {{VAULT:...}} Entry") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "nid" to "National ID (NID)",
                        "passport" to "Passport No",
                        "tin" to "TIN Number"
                    ).forEach { (presetKey, presetLabel) ->
                        FilterChip(
                            selected = normalizedKey == presetKey,
                            onClick = {
                                keyText = presetKey
                                labelText = presetLabel
                            },
                            label = { Text(presetKey.uppercase(), style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                OutlinedTextField(
                    value = keyText,
                    onValueChange = { keyText = it },
                    label = { Text("Placeholder key (e.g. nid)") },
                    supportingText = {
                        if (normalizedKey.isNotBlank()) {
                            Text("Token: {{VAULT:$normalizedKey}}")
                        }
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("vault_dialog_key_input")
                )
                OutlinedTextField(
                    value = labelText,
                    onValueChange = { labelText = it },
                    label = { Text("Display label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("vault_dialog_label_input")
                )
                OutlinedTextField(
                    value = valueText,
                    onValueChange = { valueText = it },
                    label = { Text("Protected value (encrypted locally)") },
                    singleLine = true,
                    visualTransformation = if (showSecret) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showSecret = !showSecret }) {
                            Icon(
                                imageVector = if (showSecret) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = if (showSecret) "Hide value" else "Show value"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("vault_dialog_value_input")
                )
                OutlinedTextField(
                    value = domainsText,
                    onValueChange = { domainsText = it },
                    label = { Text("Allowed domains (required)") },
                    placeholder = { Text("gov.bd, teletalk.com.bd") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("vault_dialog_domains_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val sanitized = AgentAutofillLogic.sanitizeVaultEntry(
                        ProtectedVaultEntry(
                            key = normalizedKey,
                            label = labelText,
                            value = valueText,
                            allowedDomains = parsedDomains,
                            enabled = true
                        )
                    )
                    onAdd(sanitized)
                },
                enabled = canAdd,
                modifier = Modifier.testTag("vault_dialog_confirm_button")
            ) {
                Text("Add & Encrypt")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
