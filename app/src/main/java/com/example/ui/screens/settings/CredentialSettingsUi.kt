package com.example.ui.screens.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.security.CredentialIssue
import com.example.data.security.LegacyCredentialStatus

internal fun credentialIssueMessage(context: Context, issue: CredentialIssue): String = when (issue) {
    CredentialIssue.NO_ACCOUNT -> context.getString(R.string.settings_key_no_account)
    CredentialIssue.ACCOUNT_CHANGED -> context.getString(R.string.settings_key_account_changed)
    CredentialIssue.STORAGE_UNAVAILABLE -> context.getString(R.string.settings_key_storage_unavailable)
    CredentialIssue.REENTER_REQUIRED -> context.getString(R.string.settings_key_reenter)
}

@Composable
internal fun CredentialAccountNotice(accountUid: String) {
    if (accountUid.isNotBlank()) return
    Row(
        modifier = Modifier.fillMaxWidth().testTag("txt_credential_no_account"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
        Text(
            text = stringResource(R.string.settings_key_no_account),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
    }
}

private enum class LegacyAction { CLAIM, DISCARD }

@Composable
internal fun LegacyCredentialNotice(
    status: LegacyCredentialStatus,
    accountUid: String,
    operationMessage: String?,
    operationOk: Boolean,
    onClaim: () -> Unit,
    onDiscard: () -> Unit
) {
    var action by remember(accountUid) { mutableStateOf<LegacyAction?>(null) }
    if (status.providers.isEmpty() && status.issue == null && operationMessage == null) return
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth().testTag("card_legacy_credentials")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (status.providers.isNotEmpty() || status.issue != null) {
                Text(stringResource(R.string.settings_key_legacy_title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.settings_key_legacy_message), style = MaterialTheme.typography.bodySmall)
                if (status.providers.isNotEmpty()) {
                    Text(
                        stringResource(R.string.settings_key_legacy_providers, status.providers.joinToString { it.label }),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (status.issue != null) {
                    Text(
                        stringResource(R.string.settings_key_legacy_unavailable),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(
                        onClick = { action = LegacyAction.CLAIM },
                        enabled = accountUid.isNotBlank() && status.providers.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().testTag("btn_claim_legacy_keys")
                    ) { Text(stringResource(R.string.settings_key_legacy_claim)) }
                    TextButton(
                        onClick = { action = LegacyAction.DISCARD },
                        enabled = accountUid.isNotBlank() && status.providers.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().testTag("btn_discard_legacy_keys")
                    ) { Text(stringResource(R.string.settings_key_legacy_discard)) }
                }
            }
            if (operationMessage != null) {
                Text(
                    operationMessage,
                    color = if (operationOk) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("txt_legacy_credential_status")
                )
            }
        }
    }
    if (action != null) {
        val isClaim = action == LegacyAction.CLAIM
        AlertDialog(
            onDismissRequest = { action = null },
            title = { Text(stringResource(R.string.settings_key_legacy_title)) },
            text = {
                Text(stringResource(if (isClaim) R.string.settings_key_legacy_confirm else R.string.settings_key_legacy_discard_confirm))
            },
            confirmButton = {
                TextButton(onClick = {
                    action = null
                    if (isClaim) onClaim() else onDiscard()
                }, modifier = Modifier.testTag("btn_confirm_legacy_keys")) {
                    Text(stringResource(if (isClaim) R.string.settings_key_legacy_claim else R.string.settings_key_legacy_discard))
                }
            },
            dismissButton = {
                TextButton(onClick = { action = null }) { Text(stringResource(R.string.common_cancel)) }
            },
            modifier = Modifier.testTag("dialog_legacy_keys")
        )
    }
}
