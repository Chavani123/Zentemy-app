package mx.zentemi.yuhmu.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mx.zentemi.yuhmu.data.AuthRepository
import mx.zentemi.yuhmu.data.AuthResult
import mx.zentemi.yuhmu.data.FirebaseAccountRepository
import mx.zentemi.yuhmu.data.FirebaseAccountDeletionException
import mx.zentemi.yuhmu.data.ProgressRepository
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.FirebaseAuth
import mx.zentemi.yuhmu.data.FirebaseSyncClient
import mx.zentemi.yuhmu.data.firebaseAccountError
import mx.zentemi.yuhmu.model.SecurityEvent
import mx.zentemi.yuhmu.model.User

sealed interface AuthState {
    data object Loading : AuthState
    data object LoggedOut : AuthState
    data class LoggedIn(val user: User) : AuthState
}

class AuthViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = AuthRepository(app)
    private val progressRepo = ProgressRepository(app)

    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    /** Código de recuperación recién generado: se muestra una única vez y luego se descarta. */
    private val _recoveryCode = MutableStateFlow<String?>(null)
    val recoveryCode: StateFlow<String?> = _recoveryCode.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    init {
        viewModelScope.launch {
            val user = withContext(Dispatchers.IO) { repo.restoreSession() }
            _state.value = if (user != null) AuthState.LoggedIn(user) else AuthState.LoggedOut
        }
    }

    fun clearError() { _error.value = null }
    fun dismissRecoveryCode() { _recoveryCode.value = null }

    private fun submit(block: () -> AuthResult) {
        if (_busy.value) return
        _busy.value = true
        _error.value = null
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { block() }
            when (result) {
                is AuthResult.Success -> {
                    _recoveryCode.value = result.recoveryCode
                    _state.value = AuthState.LoggedIn(result.user)
                }
                is AuthResult.Failure -> _error.value = result.message
            }
            _busy.value = false
        }
    }

    fun register(username: String, displayName: String, avatar: String, password: String) =
        submit { repo.register(username, displayName, avatar, password) }

    fun login(username: String, password: String) = submit { repo.login(username, password) }

    fun loginWithBackup(email: String, password: String, google: AuthCredential? = null) {
        val app = FirebaseApp.getApps(getApplication()).firstOrNull()
        submitCloud("No se pudo recuperar el respaldo.") {
            if (app == null) return@submitCloud "Firebase todavía no está configurado en esta instalación."
            val accounts = FirebaseAccountRepository(app)
            var opened = false
            try {
                val user = if (google == null) accounts.signInGuardian(email, password) else accounts.signInWithGoogle(google)
                if (accounts.verifyForBackup(user.uid) == null) {
                    return@submitCloud "El correo todavía no está verificado. Usa «Reenviar verificación» o entra con la cuenta de Google vinculada."
                }
                val backup = FirebaseSyncClient(app).downloadExisting(user.uid)
                when (val result = withContext(Dispatchers.IO) { repo.openCloudProfile(user.uid, backup) }) {
                    is AuthResult.Success -> {
                        opened = true
                        _state.value = AuthState.LoggedIn(result.user)
                        null
                    }
                    is AuthResult.Failure -> result.message
                }
            } finally {
                if (!opened) accounts.signOut()
            }
        }
    }

    fun resendBackupVerification(email: String, password: String) = submitCloud("No se pudo reenviar la verificación.") {
        val app = FirebaseApp.getApps(getApplication()).firstOrNull()
            ?: return@submitCloud "Firebase todavía no está configurado en esta instalación."
        if (FirebaseAccountRepository(app).resendGuardianVerification(email, password)) {
            "El correo ya está verificado. Toca «Entrar y recuperar»."
        } else {
            "Firebase aceptó el reenvío a ${email.trim()}. Busca el mensaje en Spam, Promociones o la cuarentena de tu correo institucional."
        }
    }

    fun resetBackupPassword(email: String) = submitCloud("No se pudo solicitar el cambio de contraseña.") {
        val app = FirebaseApp.getApps(getApplication()).firstOrNull()
            ?: return@submitCloud "Firebase todavía no está configurado en esta instalación."
        FirebaseAccountRepository(app).sendPasswordReset(email)
        "Si el correo está registrado, Firebase enviará el enlace para cambiar la contraseña."
    }

    private fun submitCloud(fallback: String, action: suspend () -> String?) {
        if (_busy.value || _state.value != AuthState.LoggedOut) return
        _busy.value = true
        _error.value = null
        viewModelScope.launch {
            try {
                _error.value = action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _error.value = firebaseAccountError(e, fallback)
            } finally {
                _busy.value = false
            }
        }
    }

    fun recover(username: String, code: String, newPassword: String) =
        submit { repo.recover(username, code, newPassword) }

    internal fun logout(awaitLocalWrites: suspend () -> Boolean, onSaveFailed: () -> Unit) {
        val user = (_state.value as? AuthState.LoggedIn)?.user ?: return
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                if (!awaitLocalWrites()) {
                    onSaveFailed()
                    return@launch
                }
                withContext(Dispatchers.IO) { repo.logout(user.id) }
                FirebaseApp.getApps(getApplication()).firstOrNull()?.let { FirebaseAuth.getInstance(it).signOut() }
                _recoveryCode.value = null
                _state.value = AuthState.LoggedOut
            } finally {
                _busy.value = false
            }
        }
    }

    fun unlinkBackup(
        expectedUid: String,
        username: String,
        newPassword: String,
        awaitLocalWrites: suspend () -> Boolean,
        onDone: (String?) -> Unit,
    ) {
        val user = (_state.value as? AuthState.LoggedIn)?.user
        if (user == null || _busy.value) {
            onDone("No se puede desvincular en este momento. Vuelve a intentarlo.")
            return
        }
        _busy.value = true
        viewModelScope.launch {
            try {
                if (!awaitLocalWrites()) {
                    onDone("No se pudo guardar el progreso local. Intenta desvincular el respaldo de nuevo.")
                    return@launch
                }
                val result = withContext(Dispatchers.IO) {
                    repo.unlinkFirebaseAccount(user.id, expectedUid, username, newPassword)
                }
                when (result) {
                    is AuthResult.Failure -> onDone(result.message)
                    is AuthResult.Success -> {
                        val app = FirebaseApp.getApps(getApplication()).firstOrNull()
                        app?.let {
                            val firebaseAuth = FirebaseAuth.getInstance(it)
                            if (firebaseAuth.currentUser?.uid == expectedUid) firebaseAuth.signOut()
                        }
                        WorkManager.getInstance(getApplication()).cancelUniqueWork("zentemi-progress-sync-${user.id}")
                        _recoveryCode.value = result.recoveryCode
                        _state.value = AuthState.LoggedIn(result.user)
                        onDone(null)
                    }
                }
            } finally {
                _busy.value = false
            }
        }
    }

    // ---- acciones de cuenta (devuelven null si salió bien o el mensaje de error) ----
    fun updateDisplayName(name: String, onDone: (String?) -> Unit) {
        val user = (_state.value as? AuthState.LoggedIn)?.user ?: return
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { repo.updateDisplayName(user.id, name) }
            if (r is AuthResult.Success) _state.value = AuthState.LoggedIn(r.user)
            onDone((r as? AuthResult.Failure)?.message)
        }
    }

    fun updateAvatar(avatar: String, onDone: (String?) -> Unit) {
        val user = (_state.value as? AuthState.LoggedIn)?.user ?: return
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { repo.updateAvatar(user.id, avatar) }
            if (r is AuthResult.Success) _state.value = AuthState.LoggedIn(r.user)
            onDone((r as? AuthResult.Failure)?.message)
        }
    }

    fun changePassword(old: String, new: String, onDone: (String?) -> Unit) {
        val user = (_state.value as? AuthState.LoggedIn)?.user ?: return
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { repo.changePassword(user.id, old, new) }
            onDone((r as? AuthResult.Failure)?.message)
        }
    }

    fun deleteAccount(password: String, cloudEmail: String = "", cloudPassword: String = "", google: AuthCredential? = null, onDone: (String?) -> Unit) {
        val user = (_state.value as? AuthState.LoggedIn)?.user ?: return
        viewModelScope.launch {
            val localPasswordValid = user.usesCloudLogin || withContext(Dispatchers.IO) { repo.verifyLocalPassword(user.id, password) }
            if (!localPasswordValid) {
                withContext(Dispatchers.IO) { repo.logEvent(user.id, "ACCOUNT_DELETE_FAIL") }
                onDone("La contraseña local no es correcta.")
                return@launch
            }
            val linkStatus = withContext(Dispatchers.IO) { progressRepo.syncStatus(user.id) }
            val firebaseUid = linkStatus.firebaseUid
            if (firebaseUid != null && linkStatus.linkState != "FIREBASE_DELETED") {
                val app = FirebaseApp.getApps(getApplication()).firstOrNull()
                if (app == null || (google == null && (cloudEmail.isBlank() || cloudPassword.isBlank()))) {
                    onDone("Confirma el acceso a la cuenta de respaldo para poder eliminarla.")
                    return@launch
                }
                withContext(Dispatchers.IO) { progressRepo.markAccountLinkState(user.id, "DELETE_PENDING") }
                try {
                    withContext(Dispatchers.IO) {
                        WorkManager.getInstance(getApplication()).cancelUniqueWork("zentemi-progress-sync-${user.id}")
                    }
                    withContext(Dispatchers.IO) {
                        FirebaseAccountRepository(app).deleteGuardianAccount(cloudEmail, cloudPassword, firebaseUid, google)
                    }
                    withContext(Dispatchers.IO) { progressRepo.markAccountLinkState(user.id, "FIREBASE_DELETED") }
                } catch (e: FirebaseAccountDeletionException) {
                    if (e.cloudDataDeleted) {
                        withContext(Dispatchers.IO) { progressRepo.markAccountLinkState(user.id, "CLOUD_DATA_DELETED") }
                        onDone("El respaldo ya se borró, pero Firebase no confirmó la eliminación de la cuenta. El progreso local se conserva; vuelve a intentar para terminar.")
                    } else {
                        onDone("No se completó el borrado remoto. Conservamos tu cuenta y el progreso local; revisa las credenciales o la conexión e inténtalo otra vez.")
                    }
                    return@launch
                } catch (_: Exception) {
                    onDone("No se completó el borrado remoto. Conservamos tu cuenta y el progreso local; inténtalo otra vez.")
                    return@launch
                }
            }
            val r = withContext(Dispatchers.IO) {
                repo.deleteAccount(user.id, password, cloudDeletionConfirmed = firebaseUid != null)
            }
            if (r is AuthResult.Success) {
                _recoveryCode.value = null
                _state.value = AuthState.LoggedOut
            }
            onDone((r as? AuthResult.Failure)?.message)
        }
    }

    fun logProgressReset() {
        val user = (_state.value as? AuthState.LoggedIn)?.user ?: return
        viewModelScope.launch(Dispatchers.IO) { repo.logEvent(user.id, "PROGRESS_RESET") }
    }

    suspend fun recentEvents(): List<SecurityEvent> {
        val user = (_state.value as? AuthState.LoggedIn)?.user ?: return emptyList()
        return withContext(Dispatchers.IO) { repo.recentEvents(user.id) }
    }
}
