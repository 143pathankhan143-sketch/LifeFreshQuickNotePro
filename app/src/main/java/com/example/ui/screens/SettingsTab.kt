package com.example.ui.screens

import java.util.Locale

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.ui.viewmodel.CRMViewModel
import com.example.ui.viewmodel.AuthViewModel
import com.example.auth.EmailChangeSupport
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import android.os.Build
import android.os.PowerManager
import android.content.ContentValues
import android.provider.MediaStore
import android.os.Environment
import java.text.SimpleDateFormat
import java.util.Date

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.BorderStroke
import com.example.ui.theme.LifeFreshGreen
import com.example.ui.theme.SoftLeafGreen
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.sync.SyncPreferences
import com.example.sync.SyncScheduler
import com.example.sync.SyncRuntimeFactory
import com.example.sync.model.SyncTrigger
import com.example.sync.model.SyncRunResult
import com.example.sync.SyncState
import com.example.data.database.AppDatabase
import androidx.work.WorkManager
import androidx.compose.ui.text.style.TextOverflow
import com.example.ui.viewmodel.AccountDeletionUiState
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.example.data.AppLanguage
import com.example.data.AppStrings
import com.example.data.AppLanguageManager
import com.example.data.LanguagePackMetadata
import com.example.data.LanguagePackStatus
import com.example.data.PlayLanguageInstallState
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.CheckCircle
import com.example.BuildConfig
import com.example.config.ReleaseFeatureFlags
import com.example.ui.screens.settings.*

private fun emailChangeErrorMessage(reason: EmailChangeSupport.Reason): Int = when (reason) {
    EmailChangeSupport.Reason.EMPTY -> R.string.settings_profile_email_empty
    EmailChangeSupport.Reason.PASSWORD_REQUIRED -> R.string.settings_profile_email_password_required
    EmailChangeSupport.Reason.INVALID_FORMAT,
    EmailChangeSupport.Reason.INVALID_EMAIL -> R.string.settings_profile_email_invalid
    EmailChangeSupport.Reason.SAME_EMAIL -> R.string.settings_profile_email_same
    EmailChangeSupport.Reason.ANONYMOUS_ACCOUNT,
    EmailChangeSupport.Reason.GOOGLE_PROVIDER,
    EmailChangeSupport.Reason.PROVIDER_UNSUPPORTED -> R.string.settings_profile_email_provider_unsupported
    EmailChangeSupport.Reason.OPERATION_NOT_ALLOWED -> R.string.settings_profile_email_operation_not_allowed
    EmailChangeSupport.Reason.EMAIL_ALREADY_IN_USE -> R.string.settings_profile_email_duplicate
    EmailChangeSupport.Reason.RECENT_LOGIN_REQUIRED -> R.string.settings_profile_email_recent_login
    EmailChangeSupport.Reason.REAUTHENTICATION_FAILED -> R.string.settings_profile_email_reauth_failed
    EmailChangeSupport.Reason.NETWORK -> R.string.settings_profile_email_network
    EmailChangeSupport.Reason.RATE_LIMITED -> R.string.settings_profile_email_rate_limited
    EmailChangeSupport.Reason.ACCOUNT_CHANGED -> R.string.settings_profile_email_account_changed
    EmailChangeSupport.Reason.NO_ACCOUNT -> R.string.settings_profile_email_unavailable
    EmailChangeSupport.Reason.GENERIC -> R.string.settings_profile_email_failed
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsTab(
    viewModel: CRMViewModel,
    authViewModel: com.example.ui.viewmodel.AuthViewModel,
    onOpenPolicy: (String) -> Unit,
    onRequestAuthentication: () -> Unit = {},
    activeSubScreenParam: String? = null,
    onActiveSubScreenChange: (String?) -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val currentUser by authViewModel.currentUser.collectAsStateWithLifecycle()
    val darkModeEnabled by viewModel.isDarkMode.collectAsStateWithLifecycle()
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle()
    val activeLanguageMeta by viewModel.activeLanguageMetadata.collectAsStateWithLifecycle()
    val languagePacks by viewModel.languagePacks.collectAsStateWithLifecycle()
    val playInstallState by viewModel.playLanguageInstallState.collectAsStateWithLifecycle()
    var showLanguageDialog by remember { mutableStateOf(false) }
    // Backup actions dialog states
    var showResetConfirmAlert by remember { mutableStateOf(false) }
    var showBackupHelpDialog by remember { mutableStateOf(false) }

    // Premium Backup & Restore State Properties
    var progressStatus by remember { mutableStateOf<String?>(null) }
    var backupProgressStatus by remember { mutableStateOf<String?>(null) }
    var restoreProgressStatus by remember { mutableStateOf<String?>(null) }
    var localExportProgressStatus by remember { mutableStateOf<String?>(null) }
    var localShareProgressStatus by remember { mutableStateOf<String?>(null) }
    var localImportProgressStatus by remember { mutableStateOf<String?>(null) }
    var localExportOwnerUid by rememberSaveable { mutableStateOf<String?>(null) }
    var localShareOwnerUid by rememberSaveable { mutableStateOf<String?>(null) }
    var localImportConfirmOwnerUid by rememberSaveable { mutableStateOf<String?>(null) }
    var localImportPickerOwnerUid by rememberSaveable { mutableStateOf<String?>(null) }
    val activeOperationProgress = backupProgressStatus ?: restoreProgressStatus ?: localExportProgressStatus ?: localShareProgressStatus ?: localImportProgressStatus ?: progressStatus

    fun currentBackupOwner(): String? = runCatching {
        com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid?.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun requireBackupOwner(expectedOwner: String?) {
        if (expectedOwner.isNullOrBlank() || currentBackupOwner() != expectedOwner) {
            throw com.example.data.backup.BackupException(com.example.data.backup.BackupError.ACCOUNT_CHANGED)
        }
    }

    var successDialogMsg by remember { mutableStateOf<String?>(null) }
    var successDialogTimestamp by remember { mutableStateOf<String?>(null) }
    var successDialogDescription by remember { mutableStateOf<String?>(null) }
    var errorDialogMsg by remember { mutableStateOf<String?>(null) }
    var errorDialogGuidance by remember { mutableStateOf<String?>(null) }
    var errorDialogLocalBackup by remember { mutableStateOf(false) }

    fun showLocalBackupError(title: Int, guidance: String) {
        errorDialogMsg = context.getString(title)
        errorDialogGuidance = guidance
        errorDialogLocalBackup = true
    }

    fun showLocalBackupSuccess(title: Int, detail: String) {
        successDialogMsg = context.getString(title)
        successDialogTimestamp = detail
        successDialogDescription = context.getString(R.string.backup_local_success)
    }

    var showCloudBackupConfirm by remember { mutableStateOf(false) }
    var showDeleteCloudBackupConfirm by remember { mutableStateOf(false) }
    var showCloudRestoreConfirm by remember { mutableStateOf(false) }
    var cloudRestoreConfirmOwnerUid by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(currentUser?.uid) {
        if (cloudRestoreConfirmOwnerUid != null && cloudRestoreConfirmOwnerUid != currentUser?.uid) {
            showCloudRestoreConfirm = false
            cloudRestoreConfirmOwnerUid = null
        }
    }
    val showLocalExportConfirm = localExportOwnerUid != null
    val showLocalShareConfirm = localShareOwnerUid != null
    val showLocalImportConfirm = localImportConfirmOwnerUid != null
    LaunchedEffect(currentUser?.uid) {
        val uid = currentUser?.uid
        if (localExportOwnerUid != null && localExportOwnerUid != uid) localExportOwnerUid = null
        if (localShareOwnerUid != null && localShareOwnerUid != uid) localShareOwnerUid = null
        if (localImportConfirmOwnerUid != null && localImportConfirmOwnerUid != uid) localImportConfirmOwnerUid = null
        if (localImportPickerOwnerUid != null && localImportPickerOwnerUid != uid) localImportPickerOwnerUid = null
    }
    var showLegacyClaimConfirm by remember { mutableStateOf(false) }
    var legacyLeadCount by remember { mutableStateOf(0) }
    var legacyClaimBusy by remember { mutableStateOf(false) }
    var legacyClaimOwnerUid by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(currentUser?.uid) {
        if (legacyClaimOwnerUid != null && legacyClaimOwnerUid != currentUser?.uid) {
            showLegacyClaimConfirm = false
            legacyClaimBusy = false
            legacyClaimOwnerUid = null
        }
    }
    var showBackupSuccessCard by remember { mutableStateOf(false) }

    LaunchedEffect(showBackupSuccessCard) {
        if (showBackupSuccessCard) {
            kotlinx.coroutines.delay(3500)
            showBackupSuccessCard = false
        }
    }

    val syncPreferences = remember { SyncPreferences(context) }
    var autoSyncEnabled by remember { mutableStateOf(syncPreferences.isAutomaticSyncEnabled()) }
    var showAutoSyncConsent by remember { mutableStateOf(false) }
    var showSyncDetailsDialog by remember { mutableStateOf(false) }
    var isSyncingNow by remember { mutableStateOf(false) }
    val isOperationRunning = activeOperationProgress != null || isSyncingNow
    fun localBackupBusy(): Boolean = backupProgressStatus != null || restoreProgressStatus != null ||
        localExportProgressStatus != null || localShareProgressStatus != null || localImportProgressStatus != null ||
        progressStatus != null || isSyncingNow
    val pendingUploadsCount = remember { mutableStateOf(0) }
    val unresolvedConflictsCount = remember { mutableStateOf(0) }
    var lastSyncError by remember { mutableStateOf(currentUser?.uid?.let { syncPreferences.getLastSyncError(it) }) }
    
    fun isNetworkAvailable(ctx: Context): Boolean {
        val connectivityManager = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        val network = connectivityManager?.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
    
    var isNetworkOnline by remember { mutableStateOf(isNetworkAvailable(context)) }
    LaunchedEffect(Unit) {
        while(true) {
            isNetworkOnline = isNetworkAvailable(context)
            try {
                val db = AppDatabase.getDatabase(context)
                val currentUid = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: ""
                lastSyncError = syncPreferences.getLastSyncError(currentUid)
                pendingUploadsCount.value = db.syncDao.getPendingCount(currentUid)
                unresolvedConflictsCount.value = db.syncDao.countUnresolvedConflicts(currentUid)
            } catch(e: Exception) {
                // Ignore
            }
            kotlinx.coroutines.delay(2000)
        }
    }

    // JSON file backup launcher. Consume the saved owner once, before any async work.
    val backupFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        val expectedOwner = localImportPickerOwnerUid
        localImportPickerOwnerUid = null
        if (uri == null || localImportProgressStatus != null) return@rememberLauncherForActivityResult
        if (localBackupBusy()) {
            showLocalBackupError(R.string.backup_import_error, context.getString(R.string.backup_operation_busy))
            return@rememberLauncherForActivityResult
        }
        if (expectedOwner.isNullOrBlank()) {
            showLocalBackupError(R.string.backup_import_error, com.example.data.backup.backupErrorMessage(com.example.data.backup.BackupError.ACCOUNT_CHANGED, context))
            return@rememberLauncherForActivityResult
        }
        localImportProgressStatus = context.getString(R.string.backup_progress_preparing)
        coroutineScope.launch {
            try {
                requireBackupOwner(expectedOwner)
                val inputStr = withContext(kotlinx.coroutines.Dispatchers.IO) {
                    requireBackupOwner(expectedOwner)
                    val ioContext = kotlinx.coroutines.currentCoroutineContext()
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        com.example.data.backup.LocalBackupCodec.readBounded(stream) { ioContext.ensureActive(); requireBackupOwner(expectedOwner) }
                    }
                        ?: throw com.example.data.backup.BackupException(com.example.data.backup.BackupError.INVALID_JSON)
                }
                requireBackupOwner(expectedOwner)
                localImportProgressStatus = context.getString(R.string.backup_progress_restoring)
                val result = viewModel.importBackupJson(inputStr, expectedOwner)
                if ((result.error == com.example.data.backup.BackupError.ACCOUNT_CHANGED || currentBackupOwner() != expectedOwner) &&
                    (result.imported > 0 || result.importedCallLogs > 0)) {
                    showLocalBackupError(R.string.backup_import_warning, context.getString(R.string.backup_import_account_changed_after_commit))
                    return@launch
                }
                requireBackupOwner(expectedOwner)
                localImportProgressStatus = context.getString(R.string.backup_progress_finalizing)
                if (!result.success) {
                    showLocalBackupError(R.string.backup_import_failed, com.example.data.backup.backupErrorMessage(result.error, context))
                } else {
                    val summary = result.summary(context)
                    showLocalBackupSuccess(if (result.invalid > 0 || result.conflicts > 0) R.string.backup_import_warning else R.string.backup_import_success,
                        context.getString(R.string.backup_import_time, summary, SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: com.example.data.backup.BackupException) {
                showLocalBackupError(R.string.backup_import_error, com.example.data.backup.backupErrorMessage(e.error, context))
            } catch (_: Exception) {
                showLocalBackupError(R.string.backup_import_error, context.getString(R.string.backup_read_failed))
            } finally {
                localImportProgressStatus = null
            }
        }
    }


    var activeSubScreen by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(activeSubScreen) {
        if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED && activeSubScreen == "api_keys") {
            activeSubScreen = null
        }
        onActiveSubScreenChange(activeSubScreen)
        if (activeSubScreen == "cloud") {
            withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching { com.example.data.backup.SecureExportFiles.cleanupOldJsonShares(context) }
            }
        }
    }

    LaunchedEffect(activeSubScreenParam) {
        val allowed = if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED && activeSubScreenParam == "api_keys") null else activeSubScreenParam
        if (activeSubScreen != allowed) {
            activeSubScreen = allowed
        }
    }

    BackHandler(enabled = activeSubScreen != null) {
        activeSubScreen = when (activeSubScreen) {
            "whats_new", "privacy", "terms", "support" -> "about"
            else -> null
        }
    }
    var showEditProfileDialog by remember { mutableStateOf(false) }
    var editDisplayName by remember { mutableStateOf("") }
    var editEmailAddress by remember { mutableStateOf("") }
    var editEmailCurrentPassword by rememberSaveable { mutableStateOf("") }
    var isSavingProfile by remember { mutableStateOf(false) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var currentProfilePassword by rememberSaveable { mutableStateOf("") }
    var currentProfilePasswordVisible by remember { mutableStateOf(false) }
    var newProfilePassword by rememberSaveable { mutableStateOf("") }
    var newProfilePasswordVisible by remember { mutableStateOf(false) }
    var confirmProfilePassword by rememberSaveable { mutableStateOf("") }
    var confirmProfilePasswordVisible by remember { mutableStateOf(false) }
    var isChangingPassword by remember { mutableStateOf(false) }
    var isSendingPasswordReset by remember { mutableStateOf(false) }
    var infoDialogTitle by remember { mutableStateOf<String?>(null) }
    var infoDialogMessage by remember { mutableStateOf<String?>(null) }
    val deletionNotice by authViewModel.deletionNotice.collectAsStateWithLifecycle()
    LaunchedEffect(deletionNotice) {
        val notice = deletionNotice
        if (!notice.isNullOrBlank()) {
            infoDialogTitle = context.getString(R.string.settings_account_update)
            infoDialogMessage = notice
            authViewModel.clearDeletionNotice()
        }
    }
    var showLogoutConfirmDialog by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var deleteAccountPassword by rememberSaveable { mutableStateOf("") }
    var deleteAccountPasswordVisible by remember { mutableStateOf(false) }
    var deleteAccountLocalError by remember { mutableStateOf<String?>(null) }

    val accountDeletionState by authViewModel.accountDeletionState.collectAsStateWithLifecycle()
    val isGoogle = currentUser?.providerData?.any { it.providerId == "google.com" } == true
    val usesPasswordProvider = currentUser?.providerData?.any { it.providerId == "password" } == true
    val isAnonymous = currentUser?.isAnonymous == true
    val isGuest = currentUser == null || isAnonymous
    LaunchedEffect(currentUser?.uid) { lastSyncError = syncPreferences.getLastSyncError(currentUser?.uid) }

    LaunchedEffect(currentUser?.uid, activeSubScreen) {
        val uid = currentUser?.uid
        if (activeSubScreen == "cloud" && uid != null && !isGuest) {
            viewModel.getLegacyLeadCount { count -> if (authViewModel.currentUser.value?.uid == uid) legacyLeadCount = count }
        } else legacyLeadCount = 0
    }

    val accountDeletionGoogleOptions = remember {
        GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(context.getString(R.string.default_web_client_id))
            .requestEmail()
            .build()
    }
    val accountDeletionGoogleClient = remember {
        GoogleSignIn.getClient(context, accountDeletionGoogleOptions)
    }
    val accountDeletionGoogleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            try {
                val account = GoogleSignIn.getSignedInAccountFromIntent(result.data)
                    .getResult(ApiException::class.java)
                val token = account?.idToken
                if (token.isNullOrBlank()) {
                    deleteAccountLocalError = context.getString(R.string.settings_google_verify_token)
                } else {
                    deleteAccountLocalError = null
                    authViewModel.deleteAccountWithGoogleCredential(token)
                }
            } catch (e: Exception) {
                deleteAccountLocalError = context.getString(R.string.settings_google_verify_failed)
            }
        } else {
            deleteAccountLocalError = context.getString(R.string.settings_google_verify_cancelled)
        }
    }

    val accountTypeStr = when {
        isAnonymous -> "Guest Account"
        isGoogle -> "Google Account"
        else -> "Email Account"
    }
    val loginMethodStr = when {
        isAnonymous -> "Anonymous Authentication"
        isGoogle -> "Google Sign-In Provider"
        else -> "Secure Email & Password"
    }
    val displayNameStr = when {
        isAnonymous -> "Guest User"
        !currentUser?.displayName.isNullOrBlank() -> currentUser?.displayName ?: "User"
        !currentUser?.email.isNullOrBlank() -> currentUser?.email ?: "User"
        else -> "Pro Member"
    }
    val emailStr = currentUser?.email ?: "No Email Associated"

    val profileLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(profileLifecycleOwner, activeSubScreen, currentUser?.uid) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && activeSubScreen == "profile") {
                authViewModel.refreshCurrentUser(currentUser?.uid)
            }
        }
        profileLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { profileLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(showEditProfileDialog) {
        if (showEditProfileDialog) {
            editDisplayName = displayNameStr
            editEmailAddress = currentUser?.email ?: ""
            editEmailCurrentPassword = ""
        }
    }

    LaunchedEffect(accountDeletionState) {
        if (accountDeletionState is AccountDeletionUiState.Success) {
            showDeleteAccountDialog = false
            deleteAccountPassword = ""
            deleteAccountLocalError = null
            viewModel.clearInMemoryStateOnSignOut()
            viewModel.resetCloudRestoreCheck()
            accountDeletionGoogleClient.signOut()
            Toast.makeText(context, context.getString(R.string.settings_account_deleted), Toast.LENGTH_LONG).show()
            authViewModel.clearAccountDeletionState()
        }
    }

    val creationTimestamp = currentUser?.metadata?.creationTimestamp ?: 0L
    val creationDateStr = if (creationTimestamp != 0L) {
        val sdf = java.text.SimpleDateFormat("d MMMM yyyy", java.util.Locale.getDefault())
        sdf.format(java.util.Date(creationTimestamp))
    } else {
        stringResource(R.string.settings_cloud_not_available)
    }

    val topScrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (activeSubScreen == null) {
                    Modifier.verticalScroll(topScrollState)
                } else {
                    Modifier
                }
            )
            .padding(16.dp)
            .testTag("settings_tab"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        when (if (!ReleaseFeatureFlags.AI_FEATURES_ENABLED && activeSubScreen == "api_keys") null else activeSubScreen) {
            null -> {
                // Header Row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.settings_title),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Settings Menu Items
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // My Profile
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SettingsMenuItem(
                            icon = Icons.Default.Person,
                            title = stringResource(R.string.settings_my_profile),
                            subtitle = stringResource(R.string.settings_my_profile_sub),
                            onClick = { activeSubScreen = "profile" },
                            testTag = "menu_my_profile"
                        )
                    }

                    // Dark Theme
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SettingsSwitchRow(
                            icon = if (darkModeEnabled) Icons.Default.DarkMode else Icons.Default.LightMode,
                            title = stringResource(R.string.settings_dark_theme),
                            subtitle = stringResource(R.string.settings_dark_theme_sub),
                            checked = darkModeEnabled,
                            onCheckedChange = { viewModel.toggleTheme(it) },
                            testTag = "dark_mode_switch_row"
                        )
                    }

                    // App Language
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SettingsMenuItem(
                            icon = Icons.Default.Language,
                            title = stringResource(R.string.settings_app_language),
                            subtitle = "${appLanguage.nativeName} (${appLanguage.displayName})",
                            onClick = { showLanguageDialog = true },
                            testTag = "menu_app_language"
                        )
                    }

                    // Alarm Settings
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SettingsMenuItem(
                            icon = Icons.Default.Alarm,
                            title = stringResource(R.string.settings_alarm_settings),
                            subtitle = stringResource(R.string.settings_alarm_settings_sub),
                            onClick = { activeSubScreen = "alarm" },
                            testTag = "menu_alarm_settings"
                        )
                    }

                    // Cloud Backup
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SettingsMenuItem(
                            icon = Icons.Default.Cloud,
                            title = stringResource(R.string.settings_cloud_backup),
                            subtitle = stringResource(R.string.settings_cloud_backup_sub),
                            onClick = { activeSubScreen = "cloud" },
                            testTag = "menu_cloud_backup"
                        )
                    }

                    // AI API keys are intentionally not offered in the CRM settings menu.

                    // Account & Data
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SettingsMenuItem(
                            icon = Icons.Default.ManageAccounts,
                            title = stringResource(R.string.settings_account_data),
                            subtitle = stringResource(R.string.settings_account_data_sub),
                            onClick = { activeSubScreen = "account_data" },
                            testTag = "menu_account_data"
                        )
                    }

                    // About & Support
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SettingsMenuItem(
                            icon = Icons.Default.Info,
                            title = stringResource(R.string.settings_about_support),
                            subtitle = stringResource(R.string.settings_about_support_sub),
                            onClick = { activeSubScreen = "about" },
                            testTag = "menu_about_support"
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Logout / Exit Guest Mode Button
                OutlinedButton(
                    onClick = {
                        showLogoutConfirmDialog = true
                    },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .testTag("btn_logout")
                ) {
                    Icon(
                        imageVector = if (isGuest) Icons.Default.ExitToApp else Icons.Default.Logout,
                        contentDescription = if (isGuest) stringResource(R.string.cd_exit_guest) else stringResource(R.string.cd_sign_out),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isGuest) stringResource(R.string.settings_exit_guest) else stringResource(R.string.settings_sign_out),
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
            }

            "api_keys" -> {
                if (ReleaseFeatureFlags.AI_FEATURES_ENABLED) SettingsApiKeysScreen(
                    onBack = { activeSubScreen = null },
                    accountUid = currentUser?.uid.orEmpty()
                )
            }

            "profile" -> {
                SettingsProfileScreen(
                    currentUser = currentUser,
                    isAnonymous = isAnonymous,
                    isGoogle = isGoogle,
                    usesPasswordProvider = usesPasswordProvider,
                    displayNameStr = displayNameStr,
                    emailStr = emailStr,
                    loginMethodStr = loginMethodStr,
                    darkModeEnabled = darkModeEnabled,
                    onBack = { activeSubScreen = null },
                    onEditProfileClick = { showEditProfileDialog = true },
                    onChangePasswordClick = {
                        currentProfilePassword = ""
                        newProfilePassword = ""
                        confirmProfilePassword = ""
                        showChangePasswordDialog = true
                    }
                )
            }

            "alarm" -> {
                SettingsAlarmScreen(
                    viewModel = viewModel,
                    onBack = { activeSubScreen = null }
                )
            }

            "cloud", "backup_tools", "backup_restore" -> {
                // Unified Backup & Restore Screen
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                ) {
                    IconButton(
                        onClick = { activeSubScreen = null },
                        modifier = Modifier.testTag("btn_back_to_settings")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back_settings),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.settings_backup_restore),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                val lastSyncTimeVal by viewModel.lastSyncTime.collectAsStateWithLifecycle()
                val totalCloudCustomersVal by viewModel.totalCloudCustomers.collectAsStateWithLifecycle()
                val isChecking = remember { mutableStateOf(false) }
                val allLeadsList by viewModel.allLeadsList.collectAsStateWithLifecycle()
                val isGuest = currentUser == null || isAnonymous
    LaunchedEffect(currentUser?.uid) { lastSyncError = syncPreferences.getLastSyncError(currentUser?.uid) }

                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    // --- SECTION 1: CLOUD PROTECTION & SYNC ---
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cloud,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.settings_cloud_protection),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            if (isChecking.value) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        if (isGuest) {
                            // Guest Cloud Card (Features Locked)
                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                modifier = Modifier.fillMaxWidth().testTag("guest_cloud_locked_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(64.dp)
                                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = stringResource(R.string.cd_locked),
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }

                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.settings_cloud_locked),
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            textAlign = TextAlign.Center
                                        )
                                        Text(
                                            text = stringResource(R.string.settings_cloud_locked_sub),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            textAlign = TextAlign.Center
                                        )
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                                    Column(
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.align(Alignment.Start)
                                    ) {
                                        listOf(
                                            stringResource(R.string.settings_auto_sync),
                                            stringResource(R.string.settings_cloud_backup),
                                            stringResource(R.string.settings_cloud_restore),
                                            stringResource(R.string.settings_cloud_multidevice),
                                            stringResource(R.string.settings_cloud_recovery)
                                        ).forEach { benefit ->
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = stringResource(R.string.cd_included),
                                                    tint = LifeFreshGreen,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = benefit,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }

                                    Button(
                                        onClick = onRequestAuthentication,
                                        shape = RoundedCornerShape(24.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = LifeFreshGreen),
                                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_sign_in_continue")
                                    ) {
                                        Text(stringResource(R.string.settings_signin_continue), fontWeight = FontWeight.Bold, color = Color.White)
                                    }

                                    Text(
                                        text = stringResource(R.string.settings_local_available),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            // Signed-In Cloud Experience
                            val lastSuccessTime = syncPreferences.getLastSuccessfulSyncAt(currentUser?.uid)
                            val lastBackupTimeStr = if (lastSuccessTime > 0L) {
                                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
                                sdf.format(java.util.Date(lastSuccessTime))
                            } else stringResource(R.string.sync_never)

                            val automaticSyncStatusText = when {
                                !autoSyncEnabled -> stringResource(R.string.settings_sync_auto_off)
                                !isNetworkOnline && pendingUploadsCount.value > 0 -> {
                                    val count = pendingUploadsCount.value
                                    stringResource(R.string.settings_sync_changes_internet, count)
                                }
                                !isNetworkOnline -> stringResource(R.string.settings_sync_wait_internet)
                                pendingUploadsCount.value > 0 -> {
                                    val count = pendingUploadsCount.value
                                    stringResource(R.string.settings_sync_changes_pending, count)
                                }
                                lastSyncError != null -> stringResource(R.string.settings_sync_attention)
                                else -> stringResource(R.string.settings_sync_up_to_date)
                            }
                            val automaticSyncStatusColor = when {
                                !autoSyncEnabled -> MaterialTheme.colorScheme.onSurfaceVariant
                                !isNetworkOnline || lastSyncError != null -> MaterialTheme.colorScheme.error
                                pendingUploadsCount.value > 0 -> Color(0xFFFB8C00)
                                else -> LifeFreshGreen
                            }

                            // SECTION 4: BACKUP SUCCESS FEEDBACK OVERLAY (within hierarchy)
                            if (showBackupSuccessCard) {
                                Card(
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = LifeFreshGreen.copy(alpha = 0.15f)),
                                    border = BorderStroke(1.dp, LifeFreshGreen),
                                    modifier = Modifier.fillMaxWidth().testTag("backup_success_card")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = LifeFreshGreen,
                                            modifier = Modifier.size(24.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stringResource(R.string.settings_backup_complete),
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = LifeFreshGreen
                                            )
                                            Text(
                                                text = stringResource(R.string.settings_leads_secured, allLeadsList.count { !it.isDraft }),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        IconButton(
                                            onClick = { showBackupSuccessCard = false },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = stringResource(R.string.common_dismiss),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // Cloud Protection Hero Card (Section 1)
                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth().testTag("cloud_protection_hero_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(R.string.settings_cloud_protection2),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = LifeFreshGreen.copy(alpha = 0.15f)
                                        ) {
                                            Text(
                                                text = stringResource(if (isNetworkOnline) R.string.settings_cloud_online_badge else R.string.settings_sync_wait_internet),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isNetworkOnline) LifeFreshGreen else MaterialTheme.colorScheme.error,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp).testTag("cloud_protection_status_badge")
                                            )
                                        }
                                    }

                                    Text(
                                        text = stringResource(if (isNetworkOnline) R.string.settings_cloud_online else R.string.settings_cloud_offline),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

                                    Row(
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = stringResource(R.string.settings_account),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = currentUser?.email ?: stringResource(R.string.settings_sync_none),
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                }
                            }

                            // Automatic Cloud Sync (Section 2)
                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth().testTag("automatic_sync_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CloudQueue,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(R.string.settings_auto_sync),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(modifier = Modifier.weight(1f))
                                        Switch(
                                            checked = autoSyncEnabled,
                                            onCheckedChange = { checked ->
                                                if (isGuest) {
                                                    errorDialogMsg = context.getString(R.string.settings_cloud_auth_required)
                                                    errorDialogGuidance = context.getString(R.string.settings_cloud_guest_actions)
                                                    return@Switch
                                                }
                                                if (checked) {
                                                    // Sensitive sharing: require affirmative consent with clear text first.
                                                    showAutoSyncConsent = true
                                                    return@Switch
                                                }
                                                autoSyncEnabled = false
                                                SyncScheduler.setEnabled(context, false)
                                                WorkManager.getInstance(context).cancelUniqueWork(com.example.sync.AutoSyncWorker.WORK_NAME_MUTATION)
                                            },
                                            modifier = Modifier.testTag("automatic_sync_toggle")
                                        )
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

                                    Text(
                                        text = if (autoSyncEnabled) stringResource(R.string.sync_auto_protected) else stringResource(R.string.sync_manual_only),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    Row(
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            stringResource(R.string.settings_sync_status),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            automaticSyncStatusText,
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                            color = automaticSyncStatusColor,
                                            modifier = Modifier.testTag("automatic_sync_status_text")
                                        )
                                    }
                                }
                            }

                            // Cloud Backup (Section 3)
                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth().testTag("cloud_backup_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CloudUpload,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(R.string.settings_cloud_backup),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

                                    if (backupProgressStatus != null) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = stringResource(R.string.settings_uploading),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )

                                            LinearProgressIndicator(
                                                modifier = Modifier.fillMaxWidth(),
                                                color = MaterialTheme.colorScheme.primary,
                                                trackColor = MaterialTheme.colorScheme.primaryContainer
                                            )

                                            val stageText = when (backupProgressStatus) {
                                                "Preparing..." -> stringResource(R.string.settings_cloud_stage_prepare)
                                                "Uploading..." -> stringResource(R.string.settings_cloud_stage_upload)
                                                "Deleting..." -> stringResource(R.string.settings_cloud_stage_delete)
                                                "Finalizing..." -> stringResource(R.string.settings_cloud_stage_finalize)
                                                else -> stringResource(R.string.settings_cloud_stage_processing)
                                            }

                                            Text(
                                                text = stageText,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )

                                            Text(
                                                text = stringResource(R.string.settings_keep_open_backup),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(stringResource(R.string.settings_last_backup), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text(lastBackupTimeStr, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurface)
                                            }

                                            Row(
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(stringResource(R.string.settings_db_size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text(stringResource(R.string.settings_leads_included, allLeadsList.count { !it.isDraft }), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
                                            }

                                            Spacer(modifier = Modifier.height(4.dp))

                                            Button(
                                                onClick = {
                                                    if (isGuest) {
                                                        errorDialogMsg = context.getString(R.string.settings_cloud_auth_required)
                                                        errorDialogGuidance = context.getString(R.string.settings_cloud_guest_actions)
                                                        return@Button
                                                    }
                                                    showCloudBackupConfirm = true
                                                },
                                                shape = RoundedCornerShape(20.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = LifeFreshGreen),
                                                enabled = !isOperationRunning,
                                                modifier = Modifier.fillMaxWidth().height(40.dp).testTag("btn_backup_now_card")
                                            ) {
                                                Text(stringResource(R.string.settings_backup_now), fontWeight = FontWeight.Bold, color = Color.White)
                                            }

                                            OutlinedButton(
                                                onClick = {
                                                    if (isGuest) {
                                                        errorDialogMsg = context.getString(R.string.settings_cloud_auth_required)
                                                        errorDialogGuidance = context.getString(R.string.settings_cloud_guest_actions)
                                                        return@OutlinedButton
                                                    }
                                                    showDeleteCloudBackupConfirm = true
                                                },
                                                shape = RoundedCornerShape(20.dp),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    contentColor = MaterialTheme.colorScheme.error
                                                ),
                                                enabled = !isOperationRunning,
                                                modifier = Modifier.fillMaxWidth().height(40.dp).testTag("btn_delete_cloud_backup")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.DeleteOutline,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(stringResource(R.string.settings_delete_cloud), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            }

                            // Cloud Restore (Section 5)
                            Card(
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth().testTag("cloud_restore_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CloudDownload,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = stringResource(R.string.settings_cloud_restore),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))

                                    if (restoreProgressStatus != null) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = stringResource(R.string.settings_restoring),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )

                                            LinearProgressIndicator(
                                                modifier = Modifier.fillMaxWidth(),
                                                color = MaterialTheme.colorScheme.primary,
                                                trackColor = MaterialTheme.colorScheme.primaryContainer
                                            )

                                            val stageText = when (restoreProgressStatus) {
                                                "Checking cloud backup..." -> stringResource(R.string.settings_cloud_stage_check)
                                                "Preparing..." -> stringResource(R.string.settings_cloud_stage_restore_prepare)
                                                "Restoring..." -> stringResource(R.string.settings_cloud_stage_restore)
                                                "Finalizing..." -> stringResource(R.string.settings_cloud_stage_restore_finalize)
                                                else -> stringResource(R.string.settings_cloud_stage_processing)
                                            }

                                            Text(
                                                text = stageText,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )

                                            Text(
                                                text = stringResource(R.string.settings_keep_open_restore),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(stringResource(R.string.settings_latest_backup), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Text(lastSyncTimeVal ?: stringResource(R.string.sync_never), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurface)
                                            }

                                            Row(
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(stringResource(R.string.settings_cloud_records), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                val countText = totalCloudCustomersVal?.let { stringResource(R.string.settings_cloud_count, it) } ?: stringResource(R.string.settings_cloud_not_available)
                                                Text(countText, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.onSurface)
                                            }

                                            Spacer(modifier = Modifier.height(4.dp))

                                            Button(
                                                onClick = {
                                                    if (isGuest) {
                                                        errorDialogMsg = context.getString(R.string.settings_cloud_auth_required)
                                                        errorDialogGuidance = context.getString(R.string.settings_cloud_guest_actions)
                                                        return@Button
                                                    }
                                                    val expectedOwner = currentUser?.takeUnless { it.isAnonymous }?.uid
                                                    if (expectedOwner.isNullOrBlank()) return@Button
                                                    restoreProgressStatus = "Checking cloud backup..."
                                                    viewModel.queryCloudBackupStatus { success, message, count ->
                                                        restoreProgressStatus = null
                                                        if (!success) {
                                                            errorDialogMsg = context.getString(R.string.settings_cloud_check_failed)
                                                            errorDialogGuidance = message
                                                        } else if ((count ?: 0) <= 0) {
                                                            infoDialogTitle = context.getString(R.string.settings_cloud_no_backup)
                                                            infoDialogMessage = message
                                                        } else if (currentUser?.uid == expectedOwner) {
                                                            cloudRestoreConfirmOwnerUid = expectedOwner
                                                            showCloudRestoreConfirm = true
                                                        }
                                                    }
                                                },
                                                shape = RoundedCornerShape(20.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = LifeFreshGreen),
                                                enabled = !isOperationRunning,
                                                modifier = Modifier.fillMaxWidth().height(40.dp).testTag("btn_restore_from_cloud")
                                            ) {
                                                Text(stringResource(R.string.settings_restore), fontWeight = FontWeight.Bold, color = Color.White)
                                            }
                                        }
                                    }
                                }
                            }

                            // View Sync Details action
                            OutlinedButton(
                                onClick = {
                                    if (isGuest) {
                                        errorDialogMsg = context.getString(R.string.settings_cloud_auth_required)
                                        errorDialogGuidance = context.getString(R.string.settings_cloud_guest_details)
                                        return@OutlinedButton
                                    }
                                    showSyncDetailsDialog = true
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.fillMaxWidth().testTag("view_details_button")
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text(stringResource(R.string.settings_view_sync), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // --- SECTION 2: LOCAL BACKUP & FILE TOOLS ---
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Storage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.settings_local_backup),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.weight(1f))
                            TextButton(
                                onClick = { showBackupHelpDialog = true },
                                modifier = Modifier.testTag("btn_backup_help_guide"),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Info,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(stringResource(R.string.settings_guide), style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }

                        // Local Action 1: Export JSON
                        PremiumActionCard(
                            title = stringResource(R.string.settings_export_title),
                            subtitle = stringResource(R.string.settings_export_sub),
                            icon = Icons.Default.FileUpload,
                            testTag = "btn_export_backup",
                            onClick = {
                                if (!localBackupBusy() && localImportPickerOwnerUid == null && localExportOwnerUid == null && localShareOwnerUid == null && localImportConfirmOwnerUid == null) {
                                    val owner = currentBackupOwner()
                                    if (owner == null) {
                                        showLocalBackupError(R.string.backup_export_error, com.example.data.backup.backupErrorMessage(com.example.data.backup.BackupError.ACCOUNT_CHANGED, context))
                                    } else {
                                        localExportOwnerUid = owner
                                    }
                                }
                            }
                        )

                        // Local Action 2: Import JSON
                        PremiumActionCard(
                            title = stringResource(R.string.settings_import_title),
                            subtitle = stringResource(R.string.settings_import_sub),
                            icon = Icons.Default.FileDownload,
                            testTag = "btn_import_backup",
                            onClick = {
                                if (!localBackupBusy() && localImportPickerOwnerUid == null && localExportOwnerUid == null && localShareOwnerUid == null && localImportConfirmOwnerUid == null) {
                                    val owner = currentBackupOwner()
                                    if (owner == null) {
                                        showLocalBackupError(R.string.backup_import_error, com.example.data.backup.backupErrorMessage(com.example.data.backup.BackupError.ACCOUNT_CHANGED, context))
                                    } else {
                                        localImportConfirmOwnerUid = owner
                                    }
                                }
                            }
                        )

                        if (!isGuest && legacyLeadCount != 0) {
                            PremiumActionCard(
                                title = stringResource(R.string.settings_legacy_claim_title),
                                subtitle = if (legacyLeadCount < 0) stringResource(R.string.settings_legacy_claim_count_failed)
                                    else stringResource(R.string.settings_legacy_claim_sub, legacyLeadCount),
                                icon = Icons.Default.Restore,
                                testTag = "btn_claim_legacy_data",
                                onClick = {
                                    if (!legacyClaimBusy) {
                                        val owner = currentUser?.uid
                                        if (owner != null) {
                                            if (legacyLeadCount < 0) {
                                                viewModel.getLegacyLeadCount { count -> if (authViewModel.currentUser.value?.uid == owner) legacyLeadCount = count }
                                            } else {
                                                legacyClaimOwnerUid = owner
                                                showLegacyClaimConfirm = true
                                            }
                                        }
                                    }
                                }
                            )
                        }

                        // Local Action 3: Share Backup
                        PremiumActionCard(
                            title = stringResource(R.string.settings_share_file),
                            subtitle = stringResource(R.string.settings_share_file_sub),
                            icon = Icons.Default.Share,
                            testTag = "btn_share_backup",
                            onClick = {
                                if (!localBackupBusy() && localImportPickerOwnerUid == null && localExportOwnerUid == null && localShareOwnerUid == null && localImportConfirmOwnerUid == null) {
                                    val owner = currentBackupOwner()
                                    if (owner == null) {
                                        showLocalBackupError(R.string.backup_share_error, com.example.data.backup.backupErrorMessage(com.example.data.backup.BackupError.ACCOUNT_CHANGED, context))
                                    } else {
                                        localShareOwnerUid = owner
                                    }
                                }
                            }
                        )
                    }

                    // --- SECTION 3: DANGER ZONE ---
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.settings_danger_zone),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.2.sp
                            ),
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )

                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.08f)),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteForever,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = stringResource(R.string.settings_delete_local),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                                val dangerText = context.getString(if (isGuest) R.string.settings_local_danger_guest else R.string.settings_local_danger_account)
                                Text(
                                    text = dangerText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = { showResetConfirmAlert = true },
                                    shape = RoundedCornerShape(24.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_reset_all_data")
                                ) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(imageVector = Icons.Default.DeleteForever, contentDescription = null, tint = Color.White)
                                        Text(stringResource(R.string.settings_delete_local), fontWeight = FontWeight.Bold, color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            "account_data" -> {
                SettingsAccountDataScreen(
                    isGuest = isGuest,
                    displayNameStr = displayNameStr,
                    emailStr = emailStr,
                    onBack = { activeSubScreen = null },
                    onRequestAccountDeletion = { showDeleteAccountDialog = true },
                    onGuestNotice = {
                        errorDialogMsg = context.getString(R.string.settings_guest_mode_title)
                        errorDialogGuidance = context.getString(R.string.settings_guest_delete_guidance)
                    }
                )
            }

            "about" -> {
                SettingsAboutScreen(
                    onBack = { activeSubScreen = null },
                    onNavigate = { activeSubScreen = it }
                )
            }

            "whats_new" -> {
                SettingsWhatsNewScreen(
                    onBack = { activeSubScreen = "about" }
                )
            }

            "privacy" -> {
                SettingsPrivacyScreen(
                    onBack = { activeSubScreen = "about" }
                )
            }

            "terms" -> {
                SettingsTermsScreen(
                    onBack = { activeSubScreen = "about" }
                )
            }

            "support" -> {
                SettingsSupportScreen(
                    onBack = { activeSubScreen = "about" }
                )
            }
        }
    }

    // Sign Out / Exit Guest Mode confirmation dialog
    if (showLogoutConfirmDialog) {
        Dialog(onDismissRequest = { showLogoutConfirmDialog = false }) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isGuest) Icons.Default.ExitToApp else Icons.Default.Logout,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    Text(
                        text = if (isGuest) stringResource(R.string.exit_guest_title) else stringResource(R.string.sign_out_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = if (isGuest) {
                            "You will return to the welcome screen. Your local data will remain saved on this device."
                        } else {
                            "Choose how you want to sign out."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    // PRIMARY BUTTON: Sign Out
                    Button(
                        onClick = {
                            showLogoutConfirmDialog = false
                            val owner = currentUser?.uid
                            authViewModel.logout()
                            viewModel.clearInMemoryStateOnSignOut()
                            viewModel.resetCloudRestoreCheck(owner)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("dialog_logout_confirm_btn")
                    ) {
                        Text(
                            text = if (isGuest) stringResource(R.string.exit_guest_btn) else stringResource(R.string.sign_out_btn),
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }

                    // SECONDARY BUTTON: Forget This Account
                    if (isGoogle && !isGuest) {
                        OutlinedButton(
                            onClick = {
                                showLogoutConfirmDialog = false
                                val owner = currentUser?.uid
                                accountDeletionGoogleClient.signOut().addOnCompleteListener { task ->
                                    authViewModel.logout()
                                    viewModel.clearInMemoryStateOnSignOut()
                                    viewModel.resetCloudRestoreCheck(owner)
                                    if (!task.isSuccessful) {
                                        Toast.makeText(
                                            context,
                                            "Signed out, but the saved Google account could not be cleared.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.25.dp, MaterialTheme.colorScheme.error),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color.Transparent,
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("dialog_logout_forget_account_btn")
                        ) {
                            Text(
                                text = stringResource(R.string.settings_forget_account),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        Text(
                            text = stringResource(R.string.settings_forget_account_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                        )
                    }

                    // CANCEL BUTTON
                    TextButton(
                        onClick = { showLogoutConfirmDialog = false },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .testTag("dialog_logout_cancel_btn")
                    ) {
                        Text(
                            text = stringResource(R.string.common_cancel),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showDeleteAccountDialog) {
        val isDeletingAccount = accountDeletionState is AccountDeletionUiState.Deleting
        val deletionFailure = accountDeletionState as? AccountDeletionUiState.Error
        AlertDialog(
            onDismissRequest = {
                if (!isDeletingAccount) {
                    showDeleteAccountDialog = false
                    deleteAccountPassword = ""
                    deleteAccountLocalError = null
                    authViewModel.clearAccountDeletionState()
                }
            },
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(
                    imageVector = Icons.Default.DeleteForever,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(30.dp)
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.settings_delete_account_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 520.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_delete_account_msg),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (usesPasswordProvider) {
                        OutlinedTextField(
                            value = deleteAccountPassword,
                            onValueChange = {
                                deleteAccountPassword = it
                                deleteAccountLocalError = null
                            },
                            label = { Text(stringResource(R.string.settings_current_password)) },
                            singleLine = true,
                            enabled = !isDeletingAccount,
                            visualTransformation = if (deleteAccountPasswordVisible) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                IconButton(onClick = { deleteAccountPasswordVisible = !deleteAccountPasswordVisible }) {
                                    Icon(
                                        imageVector = if (deleteAccountPasswordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = if (deleteAccountPasswordVisible) stringResource(R.string.cd_hide_password) else stringResource(R.string.cd_show_password)
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("delete_account_password_input")
                        )
                    } else if (isGoogle) {
                        Text(
                            text = stringResource(R.string.settings_google_verify),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (isDeletingAccount) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(stringResource(R.string.settings_deleting), style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    val errorText = deleteAccountLocalError ?: deletionFailure?.message
                    if (!errorText.isNullOrBlank()) {
                        Text(
                            text = errorText,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("delete_account_error")
                        )
                    }

                    if (deletionFailure?.cloudDataDeleted == true && deletionFailure.stage != com.example.account.AccountDeletionStage.SESSION) {
                        Text(
                            text = if (deletionFailure.localDataDeleted) {
                                context.getString(R.string.settings_deletion_partial_auth)
                            } else {
                                context.getString(R.string.settings_deletion_partial_local)
                            },
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when {
                            usesPasswordProvider && deleteAccountPassword.isBlank() -> {
                                deleteAccountLocalError = context.getString(R.string.settings_pw_current_empty)
                            }
                            usesPasswordProvider -> {
                                deleteAccountLocalError = null
                                authViewModel.deleteAccountWithPassword(deleteAccountPassword)
                                deleteAccountPassword = ""
                            }
                            isGoogle -> {
                                deleteAccountLocalError = null
                                accountDeletionGoogleClient.signOut().addOnCompleteListener {
                                    accountDeletionGoogleLauncher.launch(accountDeletionGoogleClient.signInIntent)
                                }
                            }
                            else -> {
                                deleteAccountLocalError = context.getString(R.string.settings_provider_not_supported)
                            }
                        }
                    },
                    enabled = !isDeletingAccount,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("dialog_delete_account_confirm_btn")
                ) {
                    Text(if (isGoogle && !usesPasswordProvider) stringResource(R.string.verify_delete) else stringResource(R.string.delete_permanently), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        showDeleteAccountDialog = false
                        deleteAccountPassword = ""
                        deleteAccountLocalError = null
                        authViewModel.clearAccountDeletionState()
                    },
                    enabled = !isDeletingAccount,
                    modifier = Modifier.testTag("dialog_delete_account_cancel_btn")
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    if (showSyncDetailsDialog) {
        val queryingText = stringResource(R.string.settings_sync_querying)
        var workerStateText by remember { mutableStateOf(queryingText) }
        var isCheckingConn by remember { mutableStateOf(false) }
        val isGuestUser = currentUser == null || isAnonymous
        LaunchedEffect(Unit) {
            try {
                val workManager = WorkManager.getInstance(context)
                val infos = workManager.getWorkInfosForUniqueWork(com.example.sync.AutoSyncWorker.WORK_NAME_PERIODIC).get()
                workerStateText = if (infos.isNotEmpty()) {
                    infos.first().state.name
                } else {
                    context.getString(R.string.settings_sync_not_scheduled)
                }
            } catch(e: Exception) {
                workerStateText = context.getString(R.string.settings_sync_unknown)
            }
        }

        AlertDialog(
            onDismissRequest = { showSyncDetailsDialog = false },
            shape = RoundedCornerShape(28.dp),
            icon = {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.settings_sync_details),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_pending_mutations), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${pendingUploadsCount.value}", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.testTag("dialog_pending_mutations"))
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_conflict_count), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("${unresolvedConflictsCount.value}", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), modifier = Modifier.testTag("dialog_conflict_count"))
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_last_sync), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val lastSuccessTime = syncPreferences.getLastSuccessfulSyncAt(currentUser?.uid)
                        val lastSuccessStr = if (lastSuccessTime > 0L) {
                            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault())
                            sdf.format(java.util.Date(lastSuccessTime))
                        } else stringResource(R.string.sync_never)
                        Text(lastSuccessStr, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_last_error), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(lastSyncError?.let { context.getString(if (it == "Some changes still need attention or retry.") R.string.settings_sync_attention else R.string.crm_cloud_failed) } ?: stringResource(R.string.settings_sync_none), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_db_version), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("9", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_sync_version), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("v1.0", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium))
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.settings_worker_state), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(workerStateText, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary))
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    OutlinedButton(
                        onClick = {
                            if (isGuestUser) {
                                errorDialogMsg = context.getString(R.string.settings_cloud_auth_required)
                                errorDialogGuidance = context.getString(R.string.settings_cloud_guest_actions)
                                showSyncDetailsDialog = false
                                return@OutlinedButton
                            }
                            isCheckingConn = true
                            viewModel.queryCloudBackupStatus { success, message, count ->
                                isCheckingConn = false
                                if (success) {
                                    successDialogMsg = context.getString(R.string.settings_cloud_connection_verified)
                                    successDialogTimestamp = message
                                } else {
                                    errorDialogMsg = context.getString(R.string.settings_cloud_connection_error)
                                    errorDialogGuidance = message
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        enabled = !isCheckingConn && !isOperationRunning,
                        modifier = Modifier.fillMaxWidth().testTag("btn_check_connection")
                    ) {
                        if (isCheckingConn) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text(stringResource(R.string.settings_check_connection), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showSyncDetailsDialog = false },
                    modifier = Modifier.testTag("dialog_done_button")
                ) {
                    Text(stringResource(R.string.common_done), fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // 1. Premium Progress Dialog Overlay
    if (activeOperationProgress != null) {
        AlertDialog(
            onDismissRequest = {},
            properties = androidx.compose.ui.window.DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            ),
            shape = RoundedCornerShape(24.dp),
            confirmButton = {},
            title = null,
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 3.dp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = activeOperationProgress,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (localExportProgressStatus != null || localShareProgressStatus != null || localImportProgressStatus != null)
                            stringResource(R.string.backup_local_progress) else stringResource(R.string.settings_updating_db),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        )
    }

    // Informational dialog for valid empty-state outcomes
    if (infoDialogTitle != null) {
        AlertDialog(
            onDismissRequest = {
                infoDialogTitle = null
                infoDialogMessage = null
            },
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = {
                Text(
                    text = infoDialogTitle ?: "Information",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Text(
                    text = infoDialogMessage ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        infoDialogTitle = null
                        infoDialogMessage = null
                    },
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LifeFreshGreen)
                ) {
                    Text(stringResource(R.string.common_ok), fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        )
    }

    // 2. Premium Success Dialog
    if (successDialogMsg != null) {
        AlertDialog(
            onDismissRequest = { successDialogMsg = null; successDialogDescription = null },
            shape = RoundedCornerShape(24.dp),
            icon = {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(LifeFreshGreen.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = LifeFreshGreen,
                        modifier = Modifier.size(32.dp)
                    )
                }
            },
            title = {
                Text(
                    text = successDialogMsg ?: stringResource(R.string.sync_action_successful),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = successDialogDescription ?: stringResource(R.string.settings_sync_success),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (successDialogTimestamp != null) {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = successDialogTimestamp ?: "",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { successDialogMsg = null; successDialogDescription = null },
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LifeFreshGreen),
                    modifier = Modifier.fillMaxWidth().height(44.dp)
                ) {
                    Text(stringResource(R.string.common_done), fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        )
    }

    // Automatic Cloud Sync consent (A5-01): shown before the first transfer in this process.
    if (showAutoSyncConsent) {
        AlertDialog(
            onDismissRequest = { showAutoSyncConsent = false },
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(
                    imageVector = Icons.Default.CloudUpload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = {
                Text(stringResource(R.string.sync_consent_title), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
            },
            text = {
                Text(stringResource(R.string.sync_consent_msg), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            confirmButton = {
                Button(
                    onClick = {
                        showAutoSyncConsent = false
                        autoSyncEnabled = true
                        SyncScheduler.setEnabled(context, true)
                        SyncScheduler.enqueueMutationSync(context)
                    },
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LifeFreshGreen),
                    modifier = Modifier.height(44.dp).testTag("btn_enable_auto_sync")
                ) {
                    Text(stringResource(R.string.sync_consent_enable), fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showAutoSyncConsent = false },
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.height(44.dp).testTag("btn_cancel_auto_sync")
                ) {
                    Text(stringResource(R.string.common_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        )
    }

    // 3. Premium Error Dialog
    if (errorDialogMsg != null) {
        AlertDialog(
            onDismissRequest = { errorDialogMsg = null; errorDialogLocalBackup = false },
            shape = RoundedCornerShape(24.dp),
            icon = {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(32.dp)
                    )
                }
            },
            title = {
                Text(
                    text = errorDialogMsg ?: stringResource(R.string.sync_warning),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = errorDialogGuidance ?: stringResource(R.string.sync_cloud_error),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (!errorDialogLocalBackup) {
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.05f)),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.15f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.settings_retry_guidance),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(12.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { errorDialogMsg = null; errorDialogLocalBackup = false },
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth().height(44.dp)
                ) {
                    Text(stringResource(R.string.settings_acknowledge), fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
        )
    }

    // 4. Cloud Backup Confirmation Dialog
    if (showCloudBackupConfirm) {
        AlertDialog(
            onDismissRequest = { showCloudBackupConfirm = false },
            shape = RoundedCornerShape(28.dp),
            icon = {
                Icon(
                    imageVector = Icons.Default.CloudUpload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp)
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.settings_confirm_backup),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.settings_confirm_backup_msg),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCloudBackupConfirm = false
                        coroutineScope.launch {
                            backupProgressStatus = "Preparing..."
                            kotlinx.coroutines.delay(600)
                            backupProgressStatus = "Uploading..."
                            kotlinx.coroutines.delay(1000)
                            viewModel.backupAllToCloud { success, message ->
                                coroutineScope.launch {
                                    backupProgressStatus = "Finalizing..."
                                    kotlinx.coroutines.delay(500)
                                    backupProgressStatus = null
                                    if (success) {
                                        successDialogMsg = context.getString(R.string.settings_cloud_sync_complete)
                                        successDialogTimestamp = context.getString(R.string.backup_import_time, message, SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()))
                                        showBackupSuccessCard = true
                                    } else {
                                        errorDialogMsg = context.getString(R.string.settings_cloud_upload_failed)
                                        errorDialogGuidance = message
                                    }
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LifeFreshGreen),
                    modifier = Modifier.height(44.dp)
                ) {
                    Text(stringResource(R.string.settings_confirm_backup_btn), fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showCloudBackupConfirm = false },
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                    modifier = Modifier.height(44.dp)
                ) {
                    Text(stringResource(R.string.common_cancel), fontWeight = FontWeight.Medium)
                }
            }
        )
    }

    // 4b. Delete Cloud Backup Confirmation Dialog
    if (showDeleteCloudBackupConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteCloudBackupConfirm = false },
            shape = RoundedCornerShape(28.dp),
            icon = {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(36.dp)
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.settings_delete_cloud_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.settings_delete_cloud_msg),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteCloudBackupConfirm = false
                        coroutineScope.launch {
                            backupProgressStatus = "Preparing..."
                            kotlinx.coroutines.delay(400)
                            backupProgressStatus = "Deleting..."
                            viewModel.deleteCloudBackup { success, message ->
                                coroutineScope.launch {
                                    backupProgressStatus = "Finalizing..."
                                    kotlinx.coroutines.delay(400)
                                    backupProgressStatus = null
                                    if (success) {
                                        successDialogMsg = context.getString(R.string.settings_cloud_delete_complete)
                                        successDialogTimestamp = context.getString(R.string.backup_import_time, message, SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()))
                                    } else {
                                        errorDialogMsg = context.getString(R.string.settings_cloud_delete_failed_title)
                                        errorDialogGuidance = message
                                    }
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.height(44.dp).testTag("btn_confirm_delete_cloud_backup")
                ) {
                    Text(stringResource(R.string.settings_delete_cloud), fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showDeleteCloudBackupConfirm = false },
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                    modifier = Modifier.height(44.dp)
                ) {
                    Text(stringResource(R.string.common_cancel), fontWeight = FontWeight.Medium)
                }
            }
        )
    }

    // 5. Cloud Restore Confirmation Dialog
    if (showCloudRestoreConfirm) {
        AlertDialog(
            onDismissRequest = { showCloudRestoreConfirm = false; cloudRestoreConfirmOwnerUid = null },
            shape = RoundedCornerShape(28.dp),
            icon = {
                Icon(
                    imageVector = Icons.Default.CloudDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp)
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.settings_confirm_restore),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.settings_restore_intro),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(start = 8.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("•", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text(stringResource(R.string.settings_restore_note1), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("•", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text(stringResource(R.string.settings_restore_note2), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("•", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text(stringResource(R.string.settings_restore_note3), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val owner = cloudRestoreConfirmOwnerUid
                        showCloudRestoreConfirm = false
                        cloudRestoreConfirmOwnerUid = null
                        restoreProgressStatus = "Restoring..."
                        viewModel.manualRestoreFromCloud(owner) { success, message ->
                            restoreProgressStatus = null
                            if (success) {
                                successDialogMsg = context.getString(R.string.settings_cloud_restore_complete)
                                successDialogTimestamp = message
                            } else {
                                errorDialogMsg = context.getString(R.string.settings_cloud_sync_error)
                                errorDialogGuidance = message
                            }
                        }
                    },
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LifeFreshGreen),
                    modifier = Modifier.height(44.dp)
                ) {
                    Text(stringResource(R.string.settings_confirm_restore_btn), fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showCloudRestoreConfirm = false; cloudRestoreConfirmOwnerUid = null },
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                    modifier = Modifier.height(44.dp)
                ) {
                    Text(stringResource(R.string.common_cancel), fontWeight = FontWeight.Medium)
                }
            }
        )
    }

    // 6. Local Export Confirmation Dialog
    if (showLocalExportConfirm) {
        AlertDialog(
            onDismissRequest = { localExportOwnerUid = null },
            shape = RoundedCornerShape(28.dp),
            icon = {
                Icon(
                    imageVector = Icons.Default.FileUpload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp)
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.settings_confirm_export),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.settings_confirm_export_msg),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val expectedOwner = localExportOwnerUid
                        localExportOwnerUid = null
                        if (!localBackupBusy() && localImportPickerOwnerUid == null) {
                            if (expectedOwner.isNullOrBlank() || currentBackupOwner() != expectedOwner) {
                                showLocalBackupError(R.string.backup_export_error, com.example.data.backup.backupErrorMessage(com.example.data.backup.BackupError.ACCOUNT_CHANGED, context))
                            } else {
                                localExportProgressStatus = context.getString(R.string.backup_progress_preparing)
                                coroutineScope.launch {
                                    var savedUri: Uri? = null
                                    var completed = false
                                    try {
                                        requireBackupOwner(expectedOwner)
                                        val data = viewModel.exportBackupJson(expectedOwner)
                                        requireBackupOwner(expectedOwner)
                                        val empty = withContext(kotlinx.coroutines.Dispatchers.IO) { com.example.data.backup.LocalBackupCodec.isEmpty(data) }
                                        requireBackupOwner(expectedOwner)
                                        if (empty) {
                                            infoDialogTitle = context.getString(R.string.settings_nothing_to_backup)
                                            infoDialogMessage = context.getString(R.string.settings_nothing_to_backup_desc)
                                            return@launch
                                        }
                                        val timestamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss-SSS", Locale.US).format(Date())
                                        val displayName = "LifeFresh_Backup_$timestamp.json"
                                        localExportProgressStatus = context.getString(R.string.backup_progress_saving)
                                        withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            requireBackupOwner(expectedOwner)
                                            val ioContext = kotlinx.coroutines.currentCoroutineContext()
                                            savedUri = saveBackupToDownloads(context, data, displayName) {
                                                ioContext.ensureActive()
                                                requireBackupOwner(expectedOwner)
                                            }
                                        }
                                        requireBackupOwner(expectedOwner)
                                        localExportProgressStatus = context.getString(R.string.backup_progress_finalizing)
                                        val uri = savedUri
                                        if (uri != null) {
                                            val location = com.example.data.backup.SecureExportFiles.displayLocation(context, uri)
                                            val detail = context.getString(R.string.backup_export_saved, location, displayName, SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date()))
                                            requireBackupOwner(expectedOwner)
                                            showLocalBackupSuccess(R.string.backup_export_success, detail)
                                            completed = true
                                        } else {
                                            showLocalBackupError(R.string.backup_export_failed, context.getString(R.string.backup_export_storage))
                                        }
                                    } catch (e: kotlinx.coroutines.CancellationException) {
                                        throw e
                                    } catch (e: com.example.data.backup.BackupException) {
                                        showLocalBackupError(R.string.backup_export_error, com.example.data.backup.backupErrorMessage(e.error, context))
                                    } catch (_: Exception) {
                                        showLocalBackupError(R.string.backup_export_error, context.getString(R.string.backup_export_storage))
                                    } finally {
                                        if (!completed) savedUri?.let { uri ->
                                            withContext(kotlinx.coroutines.NonCancellable + kotlinx.coroutines.Dispatchers.IO) {
                                                runCatching { context.contentResolver.delete(uri, null, null) }
                                            }
                                        }
                                        localExportProgressStatus = null
                                    }
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LifeFreshGreen),
                    modifier = Modifier.height(44.dp)
                ) {
                    Text(stringResource(R.string.settings_confirm_export_btn), fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { localExportOwnerUid = null },
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                    modifier = Modifier.height(44.dp)
                ) {
                    Text(stringResource(R.string.common_cancel), fontWeight = FontWeight.Medium)
                }
            }
        )
    }

    if (showLocalShareConfirm) {
        AlertDialog(
            onDismissRequest = { localShareOwnerUid = null },
            shape = RoundedCornerShape(28.dp),
            icon = {
                Icon(Icons.Default.Share, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
            },
            title = {
                Text(stringResource(R.string.settings_confirm_share), style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
            },
            text = {
                Text(stringResource(R.string.settings_confirm_share_msg), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            },
            confirmButton = {
                Button(
                    onClick = {
                        val expectedOwner = localShareOwnerUid
                        localShareOwnerUid = null
                        if (!localBackupBusy() && localImportPickerOwnerUid == null) {
                            if (expectedOwner.isNullOrBlank() || currentBackupOwner() != expectedOwner) {
                                showLocalBackupError(R.string.backup_share_error, com.example.data.backup.backupErrorMessage(com.example.data.backup.BackupError.ACCOUNT_CHANGED, context))
                            } else {
                                localShareProgressStatus = context.getString(R.string.backup_progress_preparing)
                                coroutineScope.launch {
                                    var prepared: com.example.data.backup.SecureExportFiles.PreparedShare? = null
                                    var shareLaunched = false
                                    try {
                                        requireBackupOwner(expectedOwner)
                                        val data = viewModel.exportBackupJson(expectedOwner)
                                        requireBackupOwner(expectedOwner)
                                        val empty = withContext(kotlinx.coroutines.Dispatchers.IO) { com.example.data.backup.LocalBackupCodec.isEmpty(data) }
                                        requireBackupOwner(expectedOwner)
                                        if (empty) {
                                            infoDialogTitle = context.getString(R.string.settings_nothing_to_share)
                                            infoDialogMessage = context.getString(R.string.settings_nothing_to_share_desc)
                                            return@launch
                                        }
                                        val timestamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss-SSS", Locale.US).format(Date())
                                        val displayName = "LifeFresh_Backup_$timestamp.json"
                                        localShareProgressStatus = context.getString(R.string.backup_progress_sharing)
                                        withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            requireBackupOwner(expectedOwner)
                                            val ioContext = kotlinx.coroutines.currentCoroutineContext()
                                            prepared = com.example.data.backup.SecureExportFiles.prepareJsonShare(context, data, displayName) {
                                                ioContext.ensureActive()
                                                requireBackupOwner(expectedOwner)
                                            }
                                        }
                                        requireBackupOwner(expectedOwner)
                                        val share = checkNotNull(prepared) { "Share preparation did not return a file" }
                                        context.startActivity(Intent.createChooser(share.intent, context.getString(R.string.settings_share_backup)))
                                        shareLaunched = true
                                        // The recipient may read asynchronously. Only failed/cancelled preparation
                                        // is deleted here; successful shares age out on later backup-screen visits.
                                    } catch (e: kotlinx.coroutines.CancellationException) {
                                        throw e
                                    } catch (e: com.example.data.backup.BackupException) {
                                        showLocalBackupError(R.string.backup_share_error, com.example.data.backup.backupErrorMessage(e.error, context))
                                    } catch (_: Exception) {
                                        showLocalBackupError(R.string.backup_share_error,
                                            context.getString(if (prepared != null) R.string.backup_share_launch_failed else R.string.backup_share_failed))
                                    } finally {
                                        if (!shareLaunched) prepared?.let { share ->
                                            withContext(kotlinx.coroutines.NonCancellable + kotlinx.coroutines.Dispatchers.IO) {
                                                runCatching { com.example.data.backup.SecureExportFiles.deleteShare(context, share.file) }
                                            }
                                        }
                                        localShareProgressStatus = null
                                    }
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LifeFreshGreen),
                    modifier = Modifier.height(44.dp)
                ) { Text(stringResource(R.string.settings_share_backup), fontWeight = FontWeight.Bold, color = Color.White) }
            },
            dismissButton = {
                OutlinedButton(onClick = { localShareOwnerUid = null }, shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.height(44.dp)) {
                    Text(stringResource(R.string.common_cancel), fontWeight = FontWeight.Medium)
                }
            }
        )
    }

    // 7. Local Import Confirmation Dialog
    if (showLocalImportConfirm) {
        AlertDialog(
            onDismissRequest = { localImportConfirmOwnerUid = null },
            shape = RoundedCornerShape(28.dp),
            icon = {
                Icon(
                    imageVector = Icons.Default.FileDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp)
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.settings_confirm_import),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.settings_confirm_import_msg),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val expectedOwner = localImportConfirmOwnerUid
                        localImportConfirmOwnerUid = null
                        if (!localBackupBusy() && localImportPickerOwnerUid == null) {
                            if (expectedOwner.isNullOrBlank() || currentBackupOwner() != expectedOwner) {
                                showLocalBackupError(R.string.backup_import_error, com.example.data.backup.backupErrorMessage(com.example.data.backup.BackupError.ACCOUNT_CHANGED, context))
                            } else {
                                localImportPickerOwnerUid = expectedOwner
                                try {
                                    backupFilePickerLauncher.launch("application/json")
                                } catch (_: Exception) {
                                    localImportPickerOwnerUid = null
                                    showLocalBackupError(R.string.backup_import_error, context.getString(R.string.backup_picker_failed))
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = LifeFreshGreen),
                    modifier = Modifier.height(44.dp)
                ) {
                    Text(stringResource(R.string.settings_browse_backup), fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { localImportConfirmOwnerUid = null },
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                    modifier = Modifier.height(44.dp)
                ) {
                    Text(stringResource(R.string.common_cancel), fontWeight = FontWeight.Medium)
                }
            }
        )
    }

    if (showLegacyClaimConfirm && legacyClaimOwnerUid != null && legacyClaimOwnerUid == currentUser?.uid) {
        AlertDialog(
            onDismissRequest = { if (!legacyClaimBusy) showLegacyClaimConfirm = false },
            title = { Text(stringResource(R.string.settings_legacy_claim_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.settings_legacy_claim_msg))
                    if (legacyClaimBusy) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(stringResource(R.string.settings_legacy_claim_progress))
                    }
                }
            },
            confirmButton = { TextButton(onClick = {
                val owner = legacyClaimOwnerUid ?: return@TextButton
                if (legacyClaimBusy || currentUser?.uid != owner) return@TextButton
                legacyClaimBusy = true
                viewModel.claimLegacyLeadsDetailed { success, result ->
                    if (authViewModel.currentUser.value?.uid != owner) return@claimLegacyLeadsDetailed
                    legacyClaimBusy = false
                    showLegacyClaimConfirm = false
                    if (success) {
                        legacyLeadCount = 0
                        infoDialogTitle = context.getString(R.string.settings_legacy_claim_title)
                        infoDialogMessage = if (result != null && result.processed == 0 && result.history > 0) context.getString(R.string.settings_legacy_claim_history_success, result.history)
                            else context.getString(R.string.settings_legacy_claim_success, result?.processed ?: 0)
                    } else if (result != null) {
                        legacyLeadCount = maxOf(1, result.blockedLeads + (if (result.retainedHistory > 0) 1 else 0))
                        errorDialogMsg = context.getString(R.string.settings_legacy_claim_title)
                        errorDialogGuidance = context.getString(R.string.settings_legacy_claim_partial, result.processed, result.blockedLeads, result.retainedHistory)
                    } else {
                        errorDialogMsg = context.getString(R.string.settings_legacy_claim_title)
                        errorDialogGuidance = context.getString(R.string.settings_legacy_claim_failed)
                    }
                }
            }, enabled = !legacyClaimBusy) { Text(stringResource(R.string.common_confirm)) } },
            dismissButton = { TextButton(onClick = { if (!legacyClaimBusy) showLegacyClaimConfirm = false }, enabled = !legacyClaimBusy) { Text(stringResource(R.string.common_cancel)) } }
        )
    }

    // 8. Wipe All CRM Data confirm dialog (replaces old showResetConfirmAlert)
    if (showResetConfirmAlert) {
        AlertDialog(
            onDismissRequest = { showResetConfirmAlert = false },
            shape = RoundedCornerShape(28.dp),
            icon = {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(36.dp)
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.settings_delete_local_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.settings_delete_local_msg),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirmAlert = false
                        coroutineScope.launch {
                            progressStatus = context.getString(R.string.backup_progress_preparing)
                            viewModel.resetAllData { success, resultMsg ->
                                progressStatus = null
                                if (success) {
                                    successDialogMsg = context.getString(R.string.settings_local_reset_title)
                                    successDialogTimestamp = resultMsg
                                } else {
                                    errorDialogMsg = context.getString(R.string.settings_local_reset_blocked)
                                    errorDialogGuidance = resultMsg
                                }
                            }
                        }
                    },
                    shape = RoundedCornerShape(24.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.height(44.dp).testTag("reset_confirm_confirm")
                ) {
                    Text(stringResource(R.string.settings_delete_local), fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showResetConfirmAlert = false },
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                    modifier = Modifier.height(44.dp)
                ) {
                    Text(stringResource(R.string.common_cancel), fontWeight = FontWeight.Medium)
                }
            }
        )
    }

    // Help & Backup guide dialog
    if (showBackupHelpDialog) {
        AlertDialog(
            onDismissRequest = { showBackupHelpDialog = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(stringResource(R.string.settings_backup_guide), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.settings_export_json),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.settings_export_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.settings_import_json),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.settings_import_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.settings_share_backup),
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = stringResource(R.string.settings_share_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showBackupHelpDialog = false },
                    modifier = Modifier.testTag("backup_help_close")
                ) {
                    Text(stringResource(R.string.common_ok), fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    if (showEditProfileDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!isSavingProfile) {
                    showEditProfileDialog = false
                    editEmailCurrentPassword = ""
                }
            },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(if (isAnonymous) stringResource(R.string.edit_guest_profile) else stringResource(R.string.edit_profile))
                }
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = when {
                            isAnonymous -> "Update the display name used for this local guest workspace."
                            isGoogle -> "Update your display name. Your email is managed by your Google Account."
                            else -> stringResource(R.string.settings_profile_edit_help)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = editDisplayName,
                        onValueChange = { editDisplayName = it },
                        label = { Text(stringResource(R.string.settings_display_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("edit_profile_name_input"),
                        enabled = !isSavingProfile
                    )
                    if (!isAnonymous && usesPasswordProvider) {
                        OutlinedTextField(
                            value = editEmailAddress,
                            onValueChange = { editEmailAddress = it },
                            label = { Text(stringResource(R.string.settings_email_address)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("edit_profile_email_input"),
                            enabled = !isSavingProfile
                        )
                        if (editEmailAddress.trim() != (currentUser?.email ?: "")) {
                            OutlinedTextField(
                                value = editEmailCurrentPassword,
                                onValueChange = { editEmailCurrentPassword = it },
                                label = { Text(stringResource(R.string.settings_profile_email_current_password)) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth().testTag("edit_profile_email_current_password"),
                                enabled = !isSavingProfile
                            )
                            Text(
                                text = stringResource(R.string.settings_profile_email_help),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else if (isGoogle) {
                        OutlinedTextField(
                            value = emailStr,
                            onValueChange = {},
                            label = { Text(stringResource(R.string.settings_google_email)) },
                            singleLine = true,
                            readOnly = true,
                            modifier = Modifier.fillMaxWidth().testTag("edit_profile_email_readonly")
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (editDisplayName.isBlank()) {
                            Toast.makeText(context, context.getString(R.string.settings_profile_name_empty), Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (usesPasswordProvider && editEmailAddress.isBlank()) {
                            Toast.makeText(context, context.getString(R.string.settings_profile_email_empty), Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (usesPasswordProvider && editEmailAddress.isNotBlank() && !android.util.Patterns.EMAIL_ADDRESS.matcher(editEmailAddress.trim()).matches()) {
                            Toast.makeText(context, context.getString(R.string.settings_profile_email_invalid), Toast.LENGTH_SHORT).show()
                            return@Button
                        }

                        val user = currentUser ?: return@Button
                        val nameChanged = editDisplayName.trim() != displayNameStr
                        val emailChanged = usesPasswordProvider && editEmailAddress.trim() != (user.email ?: "")
                        if (emailChanged && editEmailCurrentPassword.isBlank()) {
                            Toast.makeText(context, context.getString(R.string.settings_profile_email_password_required), Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (!nameChanged && !emailChanged) {
                            showEditProfileDialog = false
                            editEmailCurrentPassword = ""
                            return@Button
                        }

                        isSavingProfile = true
                        fun finishEmailUpdate(nameUpdated: Boolean) {
                            if (emailChanged) {
                                authViewModel.requestEmailChange(editEmailAddress.trim(), editEmailCurrentPassword) { result ->
                                    isSavingProfile = false
                                    when (result) {
                                        is EmailChangeSupport.Result.VerificationSent -> {
                                            showEditProfileDialog = false
                                            editEmailCurrentPassword = ""
                                            infoDialogTitle = context.getString(R.string.settings_profile_email_pending_title)
                                            infoDialogMessage = if (nameUpdated) {
                                                context.getString(R.string.settings_profile_name_email_pending_message, result.newEmail)
                                            } else {
                                                context.getString(R.string.settings_profile_email_pending_message, result.newEmail)
                                            }
                                        }

                                        is EmailChangeSupport.Result.Failed -> {
                                            Toast.makeText(context, context.getString(emailChangeErrorMessage(result.reason)), Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            } else {
                                isSavingProfile = false
                                editEmailCurrentPassword = ""
                                Toast.makeText(context, context.getString(R.string.settings_profile_updated), Toast.LENGTH_SHORT).show()
                                showEditProfileDialog = false
                            }
                        }

                        if (nameChanged) {
                            authViewModel.updateProfileName(editDisplayName.trim()) { success, msg ->
                                if (success) {
                                    finishEmailUpdate(nameUpdated = true)
                                } else {
                                    isSavingProfile = false
                                    Toast.makeText(context, msg ?: context.getString(R.string.settings_profile_name_failed), Toast.LENGTH_SHORT).show()
                                }
                            }
                        } else {
                            finishEmailUpdate(nameUpdated = false)
                        }
                    },
                    enabled = !isSavingProfile,
                    modifier = Modifier.testTag("btn_save_profile")
                ) {
                    if (isSavingProfile) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(stringResource(R.string.common_save))
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showEditProfileDialog = false
                        editEmailCurrentPassword = ""
                    },
                    enabled = !isSavingProfile
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    if (showChangePasswordDialog && usesPasswordProvider && !isAnonymous) {
        AlertDialog(
            onDismissRequest = {
                if (!isChangingPassword && !isSendingPasswordReset) {
                    showChangePasswordDialog = false
                }
            },
            title = { Text(stringResource(R.string.profile_change_password), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.settings_change_password_sub),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = currentProfilePassword,
                        onValueChange = { currentProfilePassword = it },
                        label = { Text(stringResource(R.string.settings_current_password)) },
                        singleLine = true,
                        enabled = !isChangingPassword && !isSendingPasswordReset,
                        visualTransformation = if (currentProfilePasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { currentProfilePasswordVisible = !currentProfilePasswordVisible }) {
                                Icon(
                                    imageVector = if (currentProfilePasswordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (currentProfilePasswordVisible) stringResource(R.string.cd_hide_password) else stringResource(R.string.cd_show_password)
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("current_password_input")
                    )
                    OutlinedTextField(
                        value = newProfilePassword,
                        onValueChange = { newProfilePassword = it },
                        label = { Text(stringResource(R.string.settings_new_password)) },
                        singleLine = true,
                        enabled = !isChangingPassword && !isSendingPasswordReset,
                        visualTransformation = if (newProfilePasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { newProfilePasswordVisible = !newProfilePasswordVisible }) {
                                Icon(
                                    imageVector = if (newProfilePasswordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (newProfilePasswordVisible) stringResource(R.string.cd_hide_password) else stringResource(R.string.cd_show_password)
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("change_password_input")
                    )
                    OutlinedTextField(
                        value = confirmProfilePassword,
                        onValueChange = { confirmProfilePassword = it },
                        label = { Text(stringResource(R.string.settings_confirm_new_password)) },
                        singleLine = true,
                        enabled = !isChangingPassword && !isSendingPasswordReset,
                        visualTransformation = if (confirmProfilePasswordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { confirmProfilePasswordVisible = !confirmProfilePasswordVisible }) {
                                Icon(
                                    imageVector = if (confirmProfilePasswordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (confirmProfilePasswordVisible) stringResource(R.string.cd_hide_password) else stringResource(R.string.cd_show_password)
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("confirm_new_password_input")
                    )
                    TextButton(
                        onClick = {
                            isSendingPasswordReset = true
                            authViewModel.sendPasswordResetEmailForCurrentUser { success, message ->
                                isSendingPasswordReset = false
                                Toast.makeText(
                                    context,
                                    message ?: if (success) "Password reset email sent" else "Failed to send password reset email",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        },
                        enabled = !isChangingPassword && !isSendingPasswordReset,
                        modifier = Modifier.align(Alignment.End).testTag("btn_profile_forgot_password")
                    ) {
                        Text(if (isSendingPasswordReset) stringResource(R.string.common_sending) else stringResource(R.string.forgot_password))
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (currentProfilePassword.isBlank()) {
                            Toast.makeText(context, context.getString(R.string.settings_pw_current_empty), Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (newProfilePassword.length < 6) {
                            Toast.makeText(context, context.getString(R.string.settings_pw_min), Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        if (newProfilePassword != confirmProfilePassword) {
                            Toast.makeText(context, context.getString(R.string.settings_pw_mismatch), Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        isChangingPassword = true
                        authViewModel.reauthenticateAndUpdatePassword(
                            currentPassword = currentProfilePassword,
                            newPassword = newProfilePassword
                        ) { success, msg ->
                            isChangingPassword = false
                            if (success) {
                                currentProfilePassword = ""
                                newProfilePassword = ""
                                confirmProfilePassword = ""
                                showChangePasswordDialog = false
                                Toast.makeText(context, context.getString(R.string.settings_pw_updated), Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, msg ?: context.getString(R.string.settings_pw_failed), Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    enabled = !isChangingPassword && !isSendingPasswordReset,
                    modifier = Modifier.testTag("btn_save_new_password")
                ) {
                    if (isChangingPassword) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(R.string.settings_update_password))
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showChangePasswordDialog = false },
                    enabled = !isChangingPassword && !isSendingPasswordReset
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }

    if (showLanguageDialog) {
        LanguageSelectionDialog(
            currentMetadata = activeLanguageMeta,
            languagePacks = languagePacks,
            playInstallState = playInstallState,
            onSelectLanguage = { lang ->
                viewModel.selectOrInstallLanguage(lang)
                if (viewModel.playLanguageDeliveryManager.isLanguageAvailable(lang)) {
                    showLanguageDialog = false
                    Toast.makeText(
                        context,
                        AppStrings.getString("settings_language_changed", lang.code),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onSelectCustomPack = { meta ->
                viewModel.setAppLanguage(meta)
                showLanguageDialog = false
                Toast.makeText(
                    context,
                    AppStrings.getString("settings_language_changed", meta.code),
                    Toast.LENGTH_SHORT
                ).show()
            },
            onDownloadPack = { meta ->
                viewModel.downloadLanguagePack(meta) { success, error ->
                    if (!success && error != null) {
                        Toast.makeText(context, if (error == "Failed to initiate language installation") context.getString(R.string.lang_install_failed) else error, Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onRemovePack = { meta ->
                val success = viewModel.removeLanguagePack(meta)
                if (success) {
                    Toast.makeText(
                        context,
                        context.getString(R.string.settings_lang_pack_removed),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onCancelPlayInstall = { sessionId ->
                viewModel.cancelLanguageInstall(sessionId)
            },
            onResetPlayInstall = {
                viewModel.resetPlayLanguageInstallState()
            },
            onDismiss = { showLanguageDialog = false }
        )
    }

}

@Composable
fun LanguageSelectionDialog(
    currentMetadata: LanguagePackMetadata,
    languagePacks: List<LanguagePackMetadata>,
    playInstallState: PlayLanguageInstallState = PlayLanguageInstallState.Idle,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectCustomPack: (LanguagePackMetadata) -> Unit = {},
    onDownloadPack: (LanguagePackMetadata) -> Unit,
    onRemovePack: (LanguagePackMetadata) -> Unit,
    onCancelPlayInstall: (Int) -> Unit = {},
    onResetPlayInstall: () -> Unit = {},
    onDismiss: () -> Unit
) {
    var packToRemove by remember { mutableStateOf<LanguagePackMetadata?>(null) }
    val scrollState = androidx.compose.foundation.rememberScrollState()

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        icon = {
            Icon(
                imageVector = Icons.Default.Language,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(
                text = stringResource(R.string.settings_language_manager),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Play Language Delivery Active State Card (Real progress, confirmation, errors)
                when (val state = playInstallState) {
                    is PlayLanguageInstallState.Pending -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.5.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.lang_preparing),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = state.language.nativeName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (state.sessionId > 0) {
                                    TextButton(onClick = { onCancelPlayInstall(state.sessionId) }) {
                                        Text(stringResource(R.string.common_cancel), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                    is PlayLanguageInstallState.Downloading -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.lang_downloading, state.language.nativeName),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        val progressText = if (state.totalBytesToDownload > 0L) {
                                            val mbDownloaded = state.bytesDownloaded / (1024.0 * 1024.0)
                                            val mbTotal = state.totalBytesToDownload / (1024.0 * 1024.0)
                                            String.format(Locale.US, "Downloaded %.2f MB / %.2f MB", mbDownloaded, mbTotal)
                                        } else {
                                            "Downloading..."
                                        }
                                        Text(
                                            text = progressText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (state.sessionId > 0) {
                                        TextButton(onClick = { onCancelPlayInstall(state.sessionId) }) {
                                            Text(stringResource(R.string.common_cancel), style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }

                                if (state.totalBytesToDownload > 0L) {
                                    val progressFraction = (state.bytesDownloaded.toFloat() / state.totalBytesToDownload.toFloat()).coerceIn(0f, 1f)
                                    LinearProgressIndicator(
                                        progress = { progressFraction },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(3.dp)),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                } else {
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(3.dp)),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                    is PlayLanguageInstallState.Installing -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.5.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.lang_installing, state.language.nativeName),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = stringResource(R.string.lang_wait),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    is PlayLanguageInstallState.RequiresUserConfirmation -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.lang_confirm_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = stringResource(R.string.lang_confirm_msg, state.language.nativeName),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    if (state.sessionId > 0) {
                                        TextButton(onClick = { onCancelPlayInstall(state.sessionId) }) {
                                            Text(stringResource(R.string.common_cancel))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    is PlayLanguageInstallState.Failed -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.lang_failed),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                                Text(
                                    text = state.errorMessage,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(onClick = { onResetPlayInstall() }) {
                                        Text(stringResource(R.string.common_dismiss), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (state.language != null) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        FilledTonalButton(
                                            onClick = {
                                                onResetPlayInstall()
                                                onSelectLanguage(state.language)
                                            }
                                        ) {
                                            Icon(imageVector = Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(stringResource(R.string.common_retry))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        // Idle, Downloaded, Installed, Canceled - no banner needed
                    }
                }

                // Section 1: Bundled Languages (Core 4)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_bundled_languages),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )

                    AppLanguage.ALL.forEach { lang ->
                        val isSelected = (lang.code.equals(currentMetadata.code, ignoreCase = true))
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                            border = BorderStroke(
                                if (isSelected) 1.5.dp else 1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectLanguage(lang) }
                                .testTag("lang_option_${lang.code}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = lang.nativeName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                        ) {
                                            Text(
                                                text = stringResource(R.string.settings_lang_installed),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = when (lang) {
                                            AppLanguage.ENGLISH -> "English (Default)"
                                            AppLanguage.HINDI -> "Hindi (Devanagari)"
                                            AppLanguage.URDU -> "Urdu (RTL)"
                                            AppLanguage.TAMIL -> "Tamil"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { onSelectLanguage(lang) },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                            }
                        }
                    }
                }

                // Section 2: Downloadable / Installed Language Packs (Dynamic)
                val dynamicPacks = languagePacks.filter { !it.isBundled }
                if (dynamicPacks.isNotEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_downloadable_languages),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )

                        dynamicPacks.forEach { pack ->
                            val isSelected = pack.code.equals(currentMetadata.code, ignoreCase = true)
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                                border = BorderStroke(
                                    if (isSelected) 1.5.dp else 1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (pack.status == LanguagePackStatus.INSTALLED) {
                                            Modifier.clickable { onSelectCustomPack(pack) }
                                        } else Modifier
                                    )
                                    .testTag("lang_pack_${pack.code}")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = pack.nativeName,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = pack.displayName,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }

                                        when (pack.status) {
                                            LanguagePackStatus.INSTALLED -> {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    IconButton(
                                                        onClick = { packToRemove = pack },
                                                        modifier = Modifier.size(36.dp).testTag("btn_remove_pack_${pack.code}")
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.DeleteOutline,
                                                            contentDescription = stringResource(R.string.remove_pack, pack.displayName),
                                                            tint = MaterialTheme.colorScheme.error,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                    RadioButton(
                                                        selected = isSelected,
                                                        onClick = { onSelectCustomPack(pack) },
                                                        colors = RadioButtonDefaults.colors(
                                                            selectedColor = MaterialTheme.colorScheme.primary
                                                        )
                                                    )
                                                }
                                            }
                                            LanguagePackStatus.AVAILABLE -> {
                                                FilledTonalButton(
                                                    onClick = { onDownloadPack(pack) },
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.testTag("btn_download_pack_${pack.code}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Download,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(stringResource(R.string.settings_lang_download), style = MaterialTheme.typography.labelMedium)
                                                }
                                            }
                                            LanguagePackStatus.DOWNLOADING -> {
                                                Text(
                                                    text = "${(pack.downloadProgress * 100).toInt()}%",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            LanguagePackStatus.FAILED -> {
                                                IconButton(
                                                    onClick = { onDownloadPack(pack) },
                                                    modifier = Modifier.testTag("btn_retry_pack_${pack.code}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Refresh,
                                                        contentDescription = stringResource(R.string.cd_retry_download),
                                                        tint = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (pack.status == LanguagePackStatus.DOWNLOADING) {
                                        androidx.compose.material3.LinearProgressIndicator(
                                            progress = { pack.downloadProgress },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(RoundedCornerShape(2.dp)),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    if (pack.status == LanguagePackStatus.FAILED && !pack.errorMessage.isNullOrBlank()) {
                                        Text(
                                            text = pack.errorMessage,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("btn_close_lang_dialog")
            ) {
                Text(stringResource(R.string.common_close))
            }
        }
    )

    // Remove Confirmation Dialog
    if (packToRemove != null) {
        val pack = packToRemove!!
        AlertDialog(
            onDismissRequest = { packToRemove = null },
            shape = RoundedCornerShape(24.dp),
            icon = {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(32.dp)
                )
            },
            title = {
                Text(
                    text = stringResource(R.string.settings_lang_remove_confirm),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Text(
                    text = "${pack.displayName} (${pack.nativeName})\n\n${stringResource(R.string.settings_lang_remove_desc)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val target = pack
                        packToRemove = null
                        onRemovePack(target)
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("btn_confirm_remove_pack")
                ) {
                    Text(stringResource(R.string.settings_lang_remove))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { packToRemove = null },
                    modifier = Modifier.testTag("btn_cancel_remove_pack")
                ) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}
