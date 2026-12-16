package com.example.ui.screens.settings

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.config.ReleaseFeatureFlags
import com.example.data.AppLanguage
import com.example.data.LanguagePackMetadata
import com.example.data.PlayLanguageInstallState
import com.example.data.security.AIQuotaManager
import com.example.data.security.CredentialIssue
import com.example.data.security.CredentialProvider
import com.example.data.security.CredentialResult
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

@Composable
fun SettingsMenuItem(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit,
    testTag: String = ""
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.15f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
        
        Spacer(modifier = Modifier.width(16.dp))
        
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        
        Icon(
            imageVector = Icons.Default.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String = ""
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.15f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            
            Spacer(modifier = Modifier.width(16.dp))
            
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(if (testTag.isNotEmpty()) "${testTag}_switch" else ""),
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        )
    }
}

@Composable
fun ProfileDetailRow(
    icon: ImageVector,
    label: String,
    value: String,
    tint: Color = MaterialTheme.colorScheme.primary,
    testTag: String = ""
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (testTag.isNotEmpty()) Modifier.testTag(testTag) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(
                    tint.copy(alpha = 0.15f),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

fun saveBackupToDownloads(context: Context, jsonText: String, displayName: String): Uri? {
    val contentResolver = context.contentResolver
    
    // Strategy 1: MediaStore for Android Q (API 29) and above
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        try {
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Download")
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
            if (uri != null) {
                contentResolver.openOutputStream(uri)?.use { outputStream ->
                    outputStream.write(jsonText.toByteArray())
                }
                return uri
            }
        } catch (e: Exception) {
            android.util.Log.e("BackupSave", "MediaStore insert failed, trying legacy fallback", e)
        }
    }
    
    // Strategy 2: Legacy public external Downloads folder (Pre-Q or as fallback)
    try {
        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (downloadsDir != null) {
            if (!downloadsDir.exists()) {
                downloadsDir.mkdirs()
            }
            val destFile = File(downloadsDir, displayName)
            FileOutputStream(destFile).use { outputStream ->
                outputStream.write(jsonText.toByteArray())
            }
            return Uri.fromFile(destFile)
        }
    } catch (e: Exception) {
        android.util.Log.e("BackupSave", "Legacy external storage copy failed, trying app folder fallback", e)
    }

    // Strategy 3: Dynamic success fallback - App-specific external download folder (No permissions needed)
    try {
        val appDownloadsDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        if (appDownloadsDir != null) {
            if (!appDownloadsDir.exists()) {
                appDownloadsDir.mkdirs()
            }
            val destFile = File(appDownloadsDir, displayName)
            FileOutputStream(destFile).use { outputStream ->
                outputStream.write(jsonText.toByteArray())
            }
            return Uri.fromFile(destFile)
        }
    } catch (e: Exception) {
        android.util.Log.e("BackupSave", "App-specific external storage copy failed", e)
    }

    return null
}

@Composable
fun PremiumActionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Icon(
                imageVector = Icons.Default.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun AccountPolicyItem(
    icon: ImageVector,
    title: String,
    description: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            modifier = Modifier.size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp
            )
        }
    }
}

@Composable
fun AIAssistantConfigCard(
    modifier: Modifier = Modifier,
    accountUid: String = ""
) {
    if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED) return
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val credentialReads = remember(accountUid) {
        listOf(CredentialProvider.GEMINI, CredentialProvider.GROQ).associateWith {
            AIQuotaManager.getCredentialRead(context, it, accountUid)
        }
    }
    var customKey by remember(accountUid) { mutableStateOf(credentialReads[CredentialProvider.GEMINI]?.key.orEmpty()) }
    var keyVisible by remember(accountUid) { mutableStateOf(false) }
    var hasByokKey by remember(accountUid) { mutableStateOf(AIQuotaManager.hasChatProviderKey(context, accountUid)) }
    var isTestingKey by remember(accountUid) { mutableStateOf(false) }
    var statusMessage by remember(accountUid) {
        mutableStateOf(credentialReads[CredentialProvider.GEMINI]?.issue?.takeUnless { it == CredentialIssue.NO_ACCOUNT }?.let { credentialIssueMessage(context, it) })
    }
    var isSuccessStatus by remember(accountUid) { mutableStateOf(credentialReads[CredentialProvider.GEMINI]?.issue == null) }
    var groqKey by remember(accountUid) { mutableStateOf(credentialReads[CredentialProvider.GROQ]?.key.orEmpty()) }
    var groqKeyVisible by remember(accountUid) { mutableStateOf(false) }
    var isTestingGroqKey by remember(accountUid) { mutableStateOf(false) }
    var groqStatusMessage by remember(accountUid) {
        mutableStateOf(credentialReads[CredentialProvider.GROQ]?.issue?.takeUnless { it == CredentialIssue.NO_ACCOUNT }?.let { credentialIssueMessage(context, it) })
    }
    var isGroqSuccessStatus by remember(accountUid) { mutableStateOf(credentialReads[CredentialProvider.GROQ]?.issue == null) }
    var legacyStatus by remember(accountUid) { mutableStateOf(AIQuotaManager.getLegacyCredentialStatus(context)) }
    var legacyOperationMessage by remember(accountUid) { mutableStateOf<String?>(null) }
    var legacyOperationOk by remember(accountUid) { mutableStateOf(true) }

    fun reportCredential(
        provider: CredentialProvider,
        result: CredentialResult,
        clearing: Boolean,
        setStatus: (String?) -> Unit,
        setOk: (Boolean) -> Unit
    ): Boolean {
        hasByokKey = AIQuotaManager.hasChatProviderKey(context, accountUid)
        setOk(result.success)
        setStatus(
            if (result.success) context.getString(
                if (clearing) R.string.settings_key_cleared else R.string.settings_key_saved, provider.label
            ) else credentialIssueMessage(context, result.issue ?: CredentialIssue.STORAGE_UNAVAILABLE)
        )
        return result.success
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header Row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = stringResource(R.string.cd_ai_config),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.settings_ai_config),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.settings_ai_config_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // BYOK access badge
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (hasByokKey) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                } else {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                },
                border = BorderStroke(
                    1.dp,
                    if (hasByokKey) MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(
                        imageVector = if (hasByokKey) Icons.Default.CheckCircle else Icons.Default.Speed,
                        contentDescription = null,
                        tint = if (hasByokKey) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(
                            if (hasByokKey) R.string.settings_ai_byok_ready
                            else R.string.settings_ai_byok_required
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (hasByokKey) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            CredentialAccountNotice(accountUid)
            LegacyCredentialNotice(
                status = legacyStatus,
                accountUid = accountUid,
                operationMessage = legacyOperationMessage,
                operationOk = legacyOperationOk,
                onClaim = {
                    val result = AIQuotaManager.claimLegacyCredentials(context, accountUid)
                    legacyStatus = AIQuotaManager.getLegacyCredentialStatus(context)
                    legacyOperationOk = result.success
                    legacyOperationMessage = if (result.success) {
                        if (customKey.isBlank()) customKey = AIQuotaManager.getCredentialRead(context, CredentialProvider.GEMINI, accountUid).key.orEmpty()
                        if (groqKey.isBlank()) groqKey = AIQuotaManager.getCredentialRead(context, CredentialProvider.GROQ, accountUid).key.orEmpty()
                        hasByokKey = AIQuotaManager.hasChatProviderKey(context, accountUid)
                        context.getString(
                            when {
                                result.claimed.isNotEmpty() -> R.string.settings_key_legacy_claimed
                                legacyStatus.providers.isNotEmpty() -> R.string.settings_key_legacy_kept
                                else -> R.string.settings_key_legacy_already_set
                            }
                        )
                    } else credentialIssueMessage(context, result.issue ?: CredentialIssue.STORAGE_UNAVAILABLE)
                },
                onDiscard = {
                    val result = AIQuotaManager.discardLegacyCredentials(context, accountUid)
                    legacyStatus = AIQuotaManager.getLegacyCredentialStatus(context)
                    legacyOperationOk = result.success
                    legacyOperationMessage = if (result.success) context.getString(R.string.settings_key_legacy_discarded)
                        else credentialIssueMessage(context, result.issue ?: CredentialIssue.STORAGE_UNAVAILABLE)
                }
            )

            // Custom Key TextField
            OutlinedTextField(
                value = customKey,
                onValueChange = {
                    customKey = it
                    statusMessage = null
                },
                label = { Text(stringResource(R.string.settings_gemini_key)) },
                placeholder = { Text(stringResource(R.string.settings_gemini_key_ph)) },
                singleLine = true,
                enabled = accountUid.isNotBlank(),
                visualTransformation = if (keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { keyVisible = !keyVisible }) {
                        Icon(
                            imageVector = if (keyVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = if (keyVisible) stringResource(R.string.cd_hide_key) else stringResource(R.string.cd_show_key)
                        )
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_custom_gemini_key")
            )

            // Buttons Row
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = {
                        val trimmed = customKey.trim()
                        if (trimmed.isNotBlank()) {
                            val result = AIQuotaManager.saveCustomGeminiKey(context, trimmed, accountUid)
                            reportCredential(CredentialProvider.GEMINI, result, false, { statusMessage = it }, { isSuccessStatus = it })
                        } else {
                            statusMessage = context.getString(R.string.settings_key_paste_valid)
                            isSuccessStatus = false
                        }
                    },
                    enabled = accountUid.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .testTag("btn_save_gemini_key")
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.common_save), style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = {
                        val trimmed = customKey.trim()
                        if (trimmed.isBlank()) {
                            statusMessage = context.getString(R.string.settings_key_enter_to_test)
                            isSuccessStatus = false
                        } else {
                            isTestingKey = true
                            statusMessage = context.getString(R.string.settings_key_testing)
                            isSuccessStatus = true
                            coroutineScope.launch {
                                val repository = com.example.data.repository.AIServiceRepository()
                                val testResult = repository.testGeminiKey(trimmed)
                                if (AIQuotaManager.getCredentialOwner(context) != accountUid) return@launch
                                isTestingKey = false
                                testResult.fold(
                                    onSuccess = {
                                        statusMessage = context.getString(R.string.settings_key_valid)
                                        isSuccessStatus = true
                                    },
                                    onFailure = { error ->
                                        val reason = error.message?.takeIf { it.isNotBlank() } ?: context.getString(R.string.common_unknown_error)
                                        statusMessage = context.getString(R.string.settings_key_test_failed, reason)
                                        isSuccessStatus = false
                                    }
                                )
                            }
                        }
                    },
                    enabled = accountUid.isNotBlank() && !isTestingKey,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1.1f)
                        .height(42.dp)
                        .testTag("btn_test_gemini_key")
                ) {
                    if (isTestingKey) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.common_test_key), style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = {
                        val result = AIQuotaManager.saveCustomGeminiKey(context, null, accountUid)
                        if (reportCredential(CredentialProvider.GEMINI, result, true, { statusMessage = it }, { isSuccessStatus = it })) {
                            customKey = ""
                        }
                    },
                    enabled = accountUid.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .weight(0.9f)
                        .height(42.dp)
                        .testTag("btn_clear_gemini_key")
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.common_clear), style = MaterialTheme.typography.labelMedium)
                }
            }

            // Status message feedback
            if (!statusMessage.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.testTag("txt_key_status_message")
                ) {
                    Icon(
                        imageVector = if (isSuccessStatus) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        tint = if (isSuccessStatus) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = statusMessage!!,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = if (isSuccessStatus) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                }
            }

            // Helper text
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier
                        .size(16.dp)
                        .padding(top = 2.dp)
                )
                Text(
                    text = stringResource(R.string.settings_gemini_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // ---------------- Groq key section (same flow as Gemini) ----------------
            HorizontalDivider(
                modifier = Modifier.padding(vertical = 2.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )

            Text(
                text = stringResource(R.string.settings_groq_key),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            OutlinedTextField(
                value = groqKey,
                onValueChange = {
                    groqKey = it
                    groqStatusMessage = null
                },
                label = { Text(stringResource(R.string.settings_groq_key2)) },
                placeholder = { Text(stringResource(R.string.settings_groq_key_ph)) },
                singleLine = true,
                enabled = accountUid.isNotBlank(),
                visualTransformation = if (groqKeyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { groqKeyVisible = !groqKeyVisible }) {
                        Icon(
                            imageVector = if (groqKeyVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                            contentDescription = if (groqKeyVisible) stringResource(R.string.cd_hide_key) else stringResource(R.string.cd_show_key)
                        )
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("input_custom_groq_key")
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Button(
                    onClick = {
                        val trimmed = groqKey.trim()
                        if (trimmed.isNotBlank()) {
                            val result = AIQuotaManager.saveCustomGroqKey(context, trimmed, accountUid)
                            reportCredential(CredentialProvider.GROQ, result, false, { groqStatusMessage = it }, { isGroqSuccessStatus = it })
                        } else {
                            groqStatusMessage = context.getString(R.string.settings_key_paste_valid)
                            isGroqSuccessStatus = false
                        }
                    },
                    enabled = accountUid.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp)
                        .testTag("btn_save_groq_key")
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.common_save), style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = {
                        val trimmed = groqKey.trim()
                        if (trimmed.isBlank()) {
                            groqStatusMessage = context.getString(R.string.settings_key_enter_to_test)
                            isGroqSuccessStatus = false
                        } else {
                            isTestingGroqKey = true
                            groqStatusMessage = context.getString(R.string.settings_key_testing)
                            isGroqSuccessStatus = true
                            coroutineScope.launch {
                                val repository = com.example.data.repository.AIServiceRepository()
                                val testResult = repository.testGroqKey(trimmed)
                                if (AIQuotaManager.getCredentialOwner(context) != accountUid) return@launch
                                isTestingGroqKey = false
                                testResult.fold(
                                    onSuccess = {
                                        groqStatusMessage = context.getString(R.string.settings_key_valid)
                                        isGroqSuccessStatus = true
                                    },
                                    onFailure = { error ->
                                        val reason = error.message?.takeIf { it.isNotBlank() } ?: context.getString(R.string.common_unknown_error)
                                        groqStatusMessage = context.getString(R.string.settings_key_test_failed, reason)
                                        isGroqSuccessStatus = false
                                    }
                                )
                            }
                        }
                    },
                    enabled = accountUid.isNotBlank() && !isTestingGroqKey,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1.1f)
                        .height(42.dp)
                        .testTag("btn_test_groq_key")
                ) {
                    if (isTestingGroqKey) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Speed,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.common_test_key), style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = {
                        val result = AIQuotaManager.saveCustomGroqKey(context, null, accountUid)
                        if (reportCredential(CredentialProvider.GROQ, result, true, { groqStatusMessage = it }, { isGroqSuccessStatus = it })) {
                            groqKey = ""
                        }
                    },
                    enabled = accountUid.isNotBlank(),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .weight(0.9f)
                        .height(42.dp)
                        .testTag("btn_clear_groq_key")
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.common_clear), style = MaterialTheme.typography.labelMedium)
                }
            }

            if (!groqStatusMessage.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.testTag("txt_groq_key_status_message")
                ) {
                    Icon(
                        imageVector = if (isGroqSuccessStatus) Icons.Default.CheckCircle else Icons.Default.Warning,
                        contentDescription = null,
                        tint = if (isGroqSuccessStatus) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = groqStatusMessage!!,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = if (isGroqSuccessStatus) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier
                        .size(16.dp)
                        .padding(top = 2.dp)
                )
                Text(
                    text = stringResource(R.string.settings_groq_help),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
