package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

import com.example.data.ActiveAccountStore
import com.example.account.AccountDeletionCoordinator
import com.example.account.AccountDeletionCredential
import com.example.account.AccountDeletionResult
import com.example.account.AccountDeletionStage
import com.example.account.AccountDeletionMessage
import com.example.account.FirebaseAccountDeletionGateway
import com.example.account.RoomAccountDeletionLocalStore
import com.example.auth.EmailChangeSupport
import com.example.auth.EmailChangeCoordinator
import com.example.auth.FirebaseEmailChangeGateway
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface AuthState {
    object Idle : AuthState
    object Loading : AuthState
    data class Success(val message: String) : AuthState
    data class Error(val message: String) : AuthState
}

sealed interface AccountDeletionUiState {
    data object Idle : AccountDeletionUiState
    data object Deleting : AccountDeletionUiState
    data object Success : AccountDeletionUiState
    data class Error(
        val message: String,
        val cloudDataDeleted: Boolean,
        val localDataDeleted: Boolean,
        val stage: AccountDeletionStage? = null
    ) : AccountDeletionUiState
}

class AuthViewModel(application: Application) : AndroidViewModel(application) {
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()

    private val _currentUser = MutableStateFlow<FirebaseUser?>(auth.currentUser)
    val currentUser: StateFlow<FirebaseUser?> = _currentUser.asStateFlow()

    private val _authState = MutableStateFlow<AuthState>(AuthState.Idle)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val guestTransitionPrefs = application.getSharedPreferences(
        "lifefresh_guest_transition_prefs",
        android.content.Context.MODE_PRIVATE
    )
    private val _pendingGuestOwnerUid = MutableStateFlow<String?>(
        guestTransitionPrefs.getString("pending_guest_owner_uid", null)
    )
    val pendingGuestOwnerUid: StateFlow<String?> = _pendingGuestOwnerUid.asStateFlow()

    private val _accountDeletionState = MutableStateFlow<AccountDeletionUiState>(AccountDeletionUiState.Idle)
    val accountDeletionState: StateFlow<AccountDeletionUiState> = _accountDeletionState.asStateFlow()

    private val accountDeletionCoordinator by lazy {
        AccountDeletionCoordinator(
            gateway = FirebaseAccountDeletionGateway(auth = auth),
            localStore = RoomAccountDeletionLocalStore(getApplication()),
            messageProvider = ::deletionMessage
        )
    }

    private val emailChangeCoordinator by lazy {
        EmailChangeCoordinator(FirebaseEmailChangeGateway(auth))
    }
    private val emailChangeInFlight = java.util.concurrent.atomic.AtomicBoolean(false)

    private val _deletionNotice = MutableStateFlow<String?>(null)
    val deletionNotice: StateFlow<String?> = _deletionNotice.asStateFlow()

    fun clearDeletionNotice() {
        _deletionNotice.value = null
    }

    init {
        val initialUser = auth.currentUser
        if (initialUser != null && initialUser.uid.isNotBlank()) {
            ActiveAccountStore.setActiveUid(getApplication(), initialUser.uid)
            if (!initialUser.isAnonymous) {
                checkAndHandlePendingDeletion(initialUser)
            }
        } else {
            ActiveAccountStore.clearActiveUid(getApplication())
        }
        auth.addAuthStateListener { firebaseAuth ->
            val user = firebaseAuth.currentUser
            val prevUid = _currentUser.value?.uid
            if (user != null && user.uid.isNotBlank()) {
                ActiveAccountStore.setActiveUid(getApplication(), user.uid)
            } else {
                ActiveAccountStore.clearActiveUid(getApplication())
            }
            _currentUser.value = user
            if (user != null && user.uid.isNotBlank() && prevUid != user.uid) {
                com.example.audio.ReminderScheduler.startCheckingForUser(getApplication(), user.uid)
                if (!user.isAnonymous) {
                    checkAndHandlePendingDeletion(user)
                }
            }
        }
    }

    fun clearState() {
        _authState.value = AuthState.Idle
    }

    fun clearAccountDeletionState() {
        _accountDeletionState.value = AccountDeletionUiState.Idle
    }

    fun beginAccountSignInFromGuest() {
        val user = auth.currentUser
        if (user == null || !user.isAnonymous || user.uid.isBlank()) {
            _authState.value = AuthState.Error(getApplication<Application>().getString(com.example.R.string.crm_guest_invalid))
            return
        }

        if (!guestTransitionPrefs.edit().putString("pending_guest_owner_uid", user.uid).commit()) {
            _authState.value = AuthState.Error(getApplication<Application>().getString(com.example.R.string.crm_guest_transition_failed))
            return
        }
        _pendingGuestOwnerUid.value = user.uid
        performLogout(clearPendingGuestTransition = false)
    }

    fun clearPendingGuestTransition() {
        if (guestTransitionPrefs.edit().remove("pending_guest_owner_uid").commit()) {
            _pendingGuestOwnerUid.value = null
        } else {
            com.example.util.SafeDiagnostics.e("GuestMigration", "Could not clear the guest transition marker", null)
        }
    }

    private fun deletionMessage(message: AccountDeletionMessage): String = getApplication<Application>().getString(when (message) {
        AccountDeletionMessage.NO_ACCOUNT -> com.example.R.string.deletion_no_account
        AccountDeletionMessage.GUEST -> com.example.R.string.deletion_guest
        AccountDeletionMessage.INVALID_OWNER -> com.example.R.string.deletion_invalid_owner
        AccountDeletionMessage.WORKSPACE_CHANGED -> com.example.R.string.deletion_workspace_changed
        AccountDeletionMessage.PASSWORD_PROVIDER -> com.example.R.string.deletion_password_provider
        AccountDeletionMessage.EMAIL_UNAVAILABLE -> com.example.R.string.deletion_email_unavailable
        AccountDeletionMessage.PASSWORD_EMPTY -> com.example.R.string.deletion_password_empty
        AccountDeletionMessage.GOOGLE_PROVIDER -> com.example.R.string.deletion_google_provider
        AccountDeletionMessage.GOOGLE_TOKEN_EMPTY -> com.example.R.string.deletion_google_token_empty
        AccountDeletionMessage.REAUTH_FAILED -> com.example.R.string.deletion_reauth_failed
        AccountDeletionMessage.PREPARATION_FAILED -> com.example.R.string.deletion_preparation_failed
        AccountDeletionMessage.REMOTE_FAILED -> com.example.R.string.deletion_remote_failed
        AccountDeletionMessage.ACCOUNT_CHANGED -> com.example.R.string.deletion_account_changed
        AccountDeletionMessage.ACCOUNT_CHANGED_AFTER_REMOTE -> com.example.R.string.deletion_account_changed_after_remote
        AccountDeletionMessage.LOCAL_FAILED -> com.example.R.string.deletion_local_failed
        AccountDeletionMessage.ACCOUNT_CHANGED_AFTER_LOCAL -> com.example.R.string.deletion_account_changed_after_local
        AccountDeletionMessage.AUTH_FAILED -> com.example.R.string.deletion_auth_failed
        AccountDeletionMessage.SESSION_FAILED -> com.example.R.string.deletion_session_failed
    })

    fun deleteAccountWithPassword(password: String) {
        deleteAccount(AccountDeletionCredential.Password(password))
    }

    fun deleteAccountWithGoogleCredential(idToken: String) {
        deleteAccount(AccountDeletionCredential.GoogleIdToken(idToken))
    }

    private fun deleteAccount(credential: AccountDeletionCredential) {
        if (_accountDeletionState.value is AccountDeletionUiState.Deleting) return
        _accountDeletionState.value = AccountDeletionUiState.Deleting
        viewModelScope.launch {
            when (val result = accountDeletionCoordinator.delete(credential)) {
                AccountDeletionResult.Success -> {
                    _currentUser.value = null
                    _accountDeletionState.value = AccountDeletionUiState.Success
                    kotlinx.coroutines.delay(1_500)
                    if (_accountDeletionState.value is AccountDeletionUiState.Success) {
                        _accountDeletionState.value = AccountDeletionUiState.Idle
                    }
                }

                is AccountDeletionResult.Failure -> {
                    _accountDeletionState.value = AccountDeletionUiState.Error(
                        message = result.message,
                        cloudDataDeleted = result.cloudDataDeleted,
                        localDataDeleted = result.localDataDeleted,
                        stage = result.stage
                    )
                }
            }
        }
    }

    fun loginWithEmail(email: String, orgPassword: String) {
        if (email.isBlank() || orgPassword.isBlank()) {
            _authState.value = AuthState.Error("Email and Password cannot be blank")
            return
        }
        _authState.value = AuthState.Loading
        auth.signInWithEmailAndPassword(email, orgPassword)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    _authState.value = AuthState.Success("Logged in successfully")
                } else {
                    val errorMsg = "Login failed. Please try again."
                    _authState.value = AuthState.Error(errorMsg)
                }
            }
    }

    fun registerWithEmail(name: String, email: String, orgPassword: String) {
        if (name.isBlank() || email.isBlank() || orgPassword.isBlank()) {
            _authState.value = AuthState.Error("All fields are required")
            return
        }
        _authState.value = AuthState.Loading
        auth.createUserWithEmailAndPassword(email, orgPassword)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val user = auth.currentUser
                    val profileUpdates = com.google.firebase.auth.UserProfileChangeRequest.Builder()
                        .setDisplayName(name)
                        .build()
                    user?.updateProfile(profileUpdates)?.addOnCompleteListener { profileTask ->
                        _authState.value = AuthState.Success("Registered successfully!")
                    } ?: run {
                        _authState.value = AuthState.Success("Registered successfully!")
                    }
                } else {
                    val errorMsg = "Registration failed. Please try again."
                    _authState.value = AuthState.Error(errorMsg)
                }
            }
    }

    fun sendPasswordResetEmail(email: String) {
        if (email.isBlank()) {
            _authState.value = AuthState.Error("Please enter your email address")
            return
        }
        _authState.value = AuthState.Loading
        auth.sendPasswordResetEmail(email)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    _authState.value = AuthState.Success("Password reset instructions sent to $email")
                } else {
                    val errorMsg = "Failed to send reset email."
                    _authState.value = AuthState.Error(errorMsg)
                }
            }
    }

    fun sendPasswordResetEmailForCurrentUser(onComplete: (Boolean, String?) -> Unit) {
        val email = auth.currentUser?.email
        if (email.isNullOrBlank()) {
            onComplete(false, "No email address is available for this account.")
            return
        }
        auth.sendPasswordResetEmail(email).addOnCompleteListener { task ->
            if (task.isSuccessful) {
                onComplete(true, "Password reset instructions sent to $email")
            } else {
                onComplete(false, "Failed to send reset email.")
            }
        }
    }

    fun loginAnonymously() {
        _authState.value = AuthState.Loading
        auth.signInAnonymously()
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    _authState.value = AuthState.Success("Logged in as Guest")
                } else {
                    val errorMsg = "Guest login failed."
                    _authState.value = AuthState.Error(errorMsg)
                }
            }
    }

    fun loginWithGoogleCredential(idToken: String) {
        _authState.value = AuthState.Loading
        val credential = com.google.firebase.auth.GoogleAuthProvider.getCredential(idToken, null)
        auth.signInWithCredential(credential)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    _authState.value = AuthState.Success("Logged in with Google")
                } else {
                    val errorMsg = "Google Sign-In failed."
                    _authState.value = AuthState.Error(errorMsg)
                }
            }
    }

    fun updateProfileName(newDisplayName: String, onComplete: (Boolean, String?) -> Unit) {
        val user = auth.currentUser
        if (user == null) {
            onComplete(false, "No user is signed in")
            return
        }
        val profileUpdates = com.google.firebase.auth.UserProfileChangeRequest.Builder()
            .setDisplayName(newDisplayName)
            .build()
        user.updateProfile(profileUpdates).addOnCompleteListener { task ->
            if (task.isSuccessful) {
                user.reload().addOnCompleteListener { reloadTask ->
                    _currentUser.value = auth.currentUser
                    onComplete(true, "Profile name updated successfully")
                }
            } else {
                val errorMsg = "Failed to update profile name"
                onComplete(false, errorMsg)
            }
        }
    }

    fun requestEmailChange(
        newEmail: String,
        currentPassword: String?,
        onComplete: (EmailChangeSupport.Result) -> Unit
    ) {
        if (!emailChangeInFlight.compareAndSet(false, true)) {
            onComplete(EmailChangeSupport.Result.Failed(EmailChangeSupport.Reason.RATE_LIMITED))
            return
        }
        viewModelScope.launch {
            val result = try {
                emailChangeCoordinator.request(newEmail, currentPassword)
            } catch (e: kotlinx.coroutines.CancellationException) {
                emailChangeInFlight.set(false)
                throw e
            } catch (_: Throwable) {
                EmailChangeSupport.Result.Failed(EmailChangeSupport.Reason.GENERIC)
            }
            emailChangeInFlight.set(false)
            withContext(Dispatchers.Main) { onComplete(result) }
        }
    }

    fun refreshCurrentUser(expectedUid: String? = null) {
        val user = auth.currentUser ?: return
        if (!expectedUid.isNullOrBlank() && user.uid != expectedUid) return
        val expected = user.uid
        user.reload().addOnCompleteListener { task ->
            val activeUser = auth.currentUser
            if (task.isSuccessful && activeUser != null && activeUser.uid == expected) {
                _currentUser.value = activeUser
            }
        }
    }

    fun updatePassword(newPassword: String, onComplete: (Boolean, String?) -> Unit) {
        val user = auth.currentUser
        if (user == null) {
            onComplete(false, "No user is signed in")
            return
        }
        user.updatePassword(newPassword).addOnCompleteListener { task ->
            if (task.isSuccessful) {
                user.reload().addOnCompleteListener { reloadTask ->
                    _currentUser.value = auth.currentUser
                    onComplete(true, "Password updated successfully")
                }
            } else {
                val errorMsg = "Failed to update password"
                onComplete(false, errorMsg)
            }
        }
    }

    fun reauthenticateAndUpdatePassword(
        currentPassword: String,
        newPassword: String,
        onComplete: (Boolean, String?) -> Unit
    ) {
        val user = auth.currentUser
        val email = user?.email
        if (user == null || email.isNullOrBlank()) {
            onComplete(false, "No email/password user is signed in.")
            return
        }

        val credential = com.google.firebase.auth.EmailAuthProvider.getCredential(email, currentPassword)
        user.reauthenticate(credential).addOnCompleteListener { reauthTask ->
            if (!reauthTask.isSuccessful) {
                onComplete(
                    false,
                    "Current password verification failed."
                )
                return@addOnCompleteListener
            }

            user.updatePassword(newPassword).addOnCompleteListener { updateTask ->
                if (updateTask.isSuccessful) {
                    user.reload().addOnCompleteListener {
                        _currentUser.value = auth.currentUser
                        onComplete(true, "Password updated successfully")
                    }
                } else {
                    onComplete(
                        false,
                        "Failed to update password"
                    )
                }
            }
        }
    }

    fun logout() {
        performLogout(clearPendingGuestTransition = true)
    }

    private fun performLogout(clearPendingGuestTransition: Boolean) {
        val appContext = getApplication<Application>()
        val outgoingUid = ActiveAccountStore.getActiveUid(appContext).ifBlank {
            auth.currentUser?.uid ?: ""
        }

        if (outgoingUid.isNotBlank()) {
            com.example.audio.ReminderScheduler.cancelAllRemindersForUser(appContext, outgoingUid)
            com.example.audio.AlarmService.stopService(appContext, outgoingUid)
            com.example.audio.ReminderScheduler.clearNotificationsForUser(appContext, outgoingUid)
        }

        com.example.audio.ReminderScheduler.activeRingingLead.value = null
        com.example.audio.ReminderScheduler.stopRingingSound()
        ActiveAccountStore.clearActiveUid(appContext)

        if (clearPendingGuestTransition) {
            clearPendingGuestTransition()
        }

        auth.signOut()
        _currentUser.value = null
        _authState.value = AuthState.Idle
    }

    /** Legacy requests are read-only: older versions could record a fake grace window. */
    fun checkAndHandlePendingDeletion(user: FirebaseUser) {
        if (user.isAnonymous || user.uid.isBlank()) return
        val uid = user.uid
        val db = FirebaseFirestore.getInstance()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val doc = Tasks.await(db.collection("users").document(uid).get(Source.SERVER))
                if (auth.currentUser?.uid != uid || !doc.exists() || doc.getString("deletionStatus") != "PENDING_DELETION") return@launch
                withContext(Dispatchers.Main) {
                    if (auth.currentUser?.uid == uid) {
                        _deletionNotice.value = getApplication<Application>().getString(com.example.R.string.settings_legacy_deletion_notice)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // An offline/permission failure is not a completed deletion and must not erase data.
            }
        }
    }
}
