package mx.zentemi.yuhmu.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withContext
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.AuthCredential
import mx.zentemi.yuhmu.data.FirebaseAccountRepository
import mx.zentemi.yuhmu.audio.AudioPlayer
import mx.zentemi.yuhmu.audio.VoiceMatcher
import mx.zentemi.yuhmu.data.*
import mx.zentemi.yuhmu.model.ChallengeResult
import mx.zentemi.yuhmu.model.Lesson
import mx.zentemi.yuhmu.model.User

import mx.zentemi.yuhmu.util.AppLanguage
import mx.zentemi.yuhmu.util.LanguageManager
import java.util.UUID

/** Contenido + progreso del usuario con sesión activa (se enlaza con bindUser al iniciar sesión). */
class YuhmuViewModel(app: Application) : AndroidViewModel(app) {

    val audio = AudioPlayer(app)
    val content = ContentRepository(app, audio)
    val voice = VoiceMatcher(app, audio)
    private val repo = ProgressRepository(app)
    val firebaseConfigured: Boolean get() = FirebaseApp.getApps(getApplication()).isNotEmpty()
    private sealed interface ProgressWriteCommand {
        val userId: Long

        data class Save(
            override val userId: Long,
            val progress: UserProgress,
            val previous: UserProgress,
            val eventId: String = UUID.randomUUID().toString(),
        ) : ProgressWriteCommand

        data class Barrier(override val userId: Long, val completion: CompletableDeferred<Boolean>) : ProgressWriteCommand
    }
    private val progressWrites = Channel<ProgressWriteCommand>(Channel.UNLIMITED)

    private var userId: Long? = null

    private val _progress = MutableStateFlow(UserProgress())
    val progress: StateFlow<UserProgress> = _progress.asStateFlow()
    private val _syncStatus = MutableStateFlow(SyncStatus(null, 0, null, null))
    val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

    private val _language = MutableStateFlow(LanguageManager.getLanguage(app))
    val language: StateFlow<AppLanguage> = _language.asStateFlow()
    private val preferences = app.getSharedPreferences("yuhmu_settings", Context.MODE_PRIVATE)
    private val _darkMode = MutableStateFlow(preferences.getBoolean("dark_mode", false))
    val darkMode: StateFlow<Boolean> = _darkMode.asStateFlow()
    init {
        LanguageManager.applyLocale(app, _language.value)
        viewModelScope.launch(Dispatchers.IO) {
            val pendingByUser = mutableMapOf<Long, ArrayDeque<ProgressWriteCommand.Save>>()
            for (command in progressWrites) {
                val id = command.userId
                val pending = pendingByUser.getOrPut(id) { ArrayDeque() }
                if (command is ProgressWriteCommand.Save) pending.addLast(command)
                val hadWrites = pending.isNotEmpty()
                val savedLocally = try {
                    // Conserva el orden de los cambios para que un reintento no pierda avances del respaldo.
                    while (pending.isNotEmpty()) {
                        val write = pending.first()
                        repo.save(id, write.progress, write.previous, write.eventId)
                        pending.removeFirst()
                    }
                    pendingByUser.remove(id)
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    if (userId == id) _syncStatus.value = _syncStatus.value.copy(lastError = "No se pudo guardar el progreso local. Intenta de nuevo.")
                    false
                }
                if (hadWrites && savedLocally) {
                    try {
                        val status = repo.syncStatus(id)
                        if (userId == id) _syncStatus.value = status
                        if (status.firebaseUid != null && status.pendingCount > 0) ProgressSyncWorker.enqueue(getApplication(), id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        if (userId == id) _syncStatus.value = _syncStatus.value.copy(lastError = "El progreso se guardó. No se pudo iniciar el respaldo.")
                    }
                }
                if (command is ProgressWriteCommand.Barrier) command.completion.complete(savedLocally)
            }
        }
    }
    private val _pendingAchievementIDs = MutableStateFlow<List<String>>(emptyList())
    val pendingAchievementIDs: StateFlow<List<String>> = _pendingAchievementIDs.asStateFlow()
    fun clearPendingAchievements() { _pendingAchievementIDs.value = emptyList() }

    fun setLanguage(lang: AppLanguage) {
        LanguageManager.setLanguage(getApplication(), lang)
        _language.value = lang
    }

    fun setDarkMode(enabled: Boolean) {
        preferences.edit().putBoolean("dark_mode", enabled).apply()
        _darkMode.value = enabled
    }

    fun bindUser(user: User) {
        if (userId == user.id) {
            _progress.value = _progress.value.copy(name = user.displayName)
            return
        }
        userId = user.id
        _progress.value = UserProgress(name = user.displayName, selectedAvatar = user.avatar)
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { repo.load(user.id) }
            if (userId == user.id) {
                _progress.value = loaded.copy(name = user.displayName, selectedAvatar = user.avatar)
                refreshSyncStatus(user.id)
                if (_syncStatus.value.firebaseUid != null && _syncStatus.value.pendingCount > 0) {
                    ProgressSyncWorker.enqueue(getApplication(), user.id)
                }
            }
        }
    }

    fun setAvatar(avatarId: String): Boolean {
        val character = mx.zentemi.yuhmu.model.AppCharacter.entries.firstOrNull { it.id == avatarId }
            ?: return false
        if (userId == null || !_progress.value.canUseCharacter(character)) return false
        update { it.copy(selectedAvatar = character.id) }
        return true
    }
    fun setDisplayName(name: String) = update { it.copy(name = name) }

    fun unbind() {
        userId = null
        _progress.value = UserProgress()
        _syncStatus.value = SyncStatus(null, 0, null, null)
        clearPendingAchievements()
    }

    private fun update(totalLessons: Int? = null, revealNewAchievements: Boolean = false, transform: (UserProgress) -> UserProgress) {
        val id = userId ?: return
        val previous = _progress.value
        val next = transform(previous).withBadges(totalLessons)
        if (revealNewAchievements) _pendingAchievementIDs.value = next.badges.filter { it !in previous.badges }
        _progress.value = next
        progressWrites.trySend(ProgressWriteCommand.Save(id, next, previous))
    }

    internal suspend fun awaitProgressWrites(): Boolean {
        val id = userId ?: return false
        val barrier = CompletableDeferred<Boolean>()
        progressWrites.send(ProgressWriteCommand.Barrier(id, barrier))
        return barrier.await()
    }

    suspend fun linkFirebaseAccount(firebaseUid: String): Boolean {
        val id = userId ?: return false
        val progress = _progress.value
        val linked = withContext(Dispatchers.IO) { repo.linkFirebaseAccount(id, firebaseUid, progress) }
        if (linked) {
            refreshSyncStatus(id)
            ProgressSyncWorker.enqueue(getApplication(), id)
        }
        return linked
    }

    suspend fun createGuardianCloudAccount(email: String, password: String): String = withContext(Dispatchers.IO) {
        val app = FirebaseApp.getApps(getApplication()).firstOrNull()
            ?: return@withContext "Firebase aún no está configurado en este dispositivo."
        try {
            val mailError = FirebaseAccountRepository(app).createGuardianAccount(email, password)
            if (mailError == null) {
                "Cuenta de respaldo creada. Firebase aceptó la solicitud de verificación. Confirma el correo y toca «Vincular y recuperar»."
            } else {
                "La cuenta ya existe. " + firebaseAccountError(mailError, "Firebase no aceptó el envío de verificación.") +
                    " Usa «Reenviar correo de verificación»."
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseAuthException) {
            when (e.errorCode) {
                "ERROR_EMAIL_ALREADY_IN_USE" -> "Ese correo ya tiene cuenta en Firebase. Usa ‘Reenviar verificación’ o ‘Vincular y recuperar’."
                "ERROR_WEAK_PASSWORD" -> "La contraseña debe tener al menos 6 caracteres."
                "ERROR_INVALID_EMAIL" -> "Revisa el formato del correo."
                else -> firebaseAccountError(e, "Firebase no pudo crear la cuenta.")
            }
        } catch (e: Exception) { firebaseAccountError(e, "No se pudo crear la cuenta en Firebase.") }
    }

    suspend fun resendGuardianVerification(email: String, password: String): String = withContext(Dispatchers.IO) {
        val app = FirebaseApp.getApps(getApplication()).firstOrNull()
            ?: return@withContext "Firebase aún no está configurado en este dispositivo."
        try {
            val alreadyVerified = FirebaseAccountRepository(app).resendGuardianVerification(email, password)
            if (alreadyVerified) "Ese correo ya está verificado. Ahora toca ‘Vincular y recuperar’."
            else "Firebase aceptó el reenvío a ${email.trim()}. Busca el mensaje en Spam, Promociones o la cuarentena de tu correo institucional."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) { firebaseAccountError(e, "Firebase no pudo reenviar la verificación.") }
    }

    suspend fun sendGuardianPasswordReset(email: String): String = withContext(Dispatchers.IO) {
        val app = FirebaseApp.getApps(getApplication()).firstOrNull()
            ?: return@withContext "Firebase aún no está configurado en este dispositivo."
        try {
            FirebaseAccountRepository(app).sendPasswordReset(email)
            "Si el correo está registrado, Firebase enviará el enlace para restablecer la contraseña."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            firebaseAccountError(e, "Firebase rechazó la solicitud de restablecimiento.")
        }
    }

    suspend fun connectGuardianCloudAccount(email: String, password: String, google: AuthCredential? = null): String {
        val id = userId ?: return "Inicia sesión en tu cuenta local primero."
        val app = FirebaseApp.getApps(getApplication()).firstOrNull()
            ?: return "Firebase aún no está configurado en este dispositivo."
        val accounts = FirebaseAccountRepository(app)
        var connected = false
        return try {
            val status = withContext(Dispatchers.IO) { repo.syncStatus(id) }
            if (status.linkState in setOf("DELETE_PENDING", "CLOUD_DATA_DELETED", "FIREBASE_DELETED")) {
                return "Primero termina el proceso de eliminación de la cuenta vinculada."
            }
            val guardian = if (google == null) accounts.signInGuardian(email, password) else accounts.signInWithGoogle(google)
            if (status.firebaseUid != null && guardian.uid != status.firebaseUid) {
                return "Esa cuenta de Firebase no corresponde al respaldo vinculado. Usa el acceso que vinculaste originalmente."
            }
            if (accounts.verifyForBackup(guardian.uid) == null) {
                return "Firebase todavía no reconoce este correo como verificado."
            }
            if (status.firebaseUid != null) {
                connected = true
                ProgressSyncWorker.enqueue(getApplication(), id)
                refreshSyncStatus(id)
                return "Sesión restablecida. Zentemi reanudará el respaldo pendiente."
            }
            val remote = FirebaseSyncClient(app).downloadExisting(guardian.uid)
            if (!awaitProgressWrites()) return "No se pudo guardar el progreso local. Intenta vincular el respaldo de nuevo."
            if (userId != id) return "Vuelve a abrir tu perfil antes de vincular el respaldo."
            val previous = _progress.value
            val merged = if (remote == null) previous else mergeRestoredProgress(previous, remote)
            if (!withContext(Dispatchers.IO) { repo.linkFirebaseAccount(id, guardian.uid, merged) }) {
                return "La cuenta de respaldo o el perfil local ya están vinculados en este celular."
            }
            connected = true
            _progress.value = merged
            refreshSyncStatus(id)
            ProgressSyncWorker.enqueue(getApplication(), id)
            "Cuenta vinculada. El progreso local y el respaldo se están combinando; los cambios pendientes se enviarán cuando haya conexión."
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            firebaseAccountError(e, "No se pudo vincular la cuenta.")
        } finally {
            if (!connected) accounts.signOut()
        }
    }

    suspend fun refreshSyncStatus() {
        val localUserId = userId ?: return
        refreshSyncStatus(localUserId)
    }

    suspend fun retryProgressSync(): String {
        val id = userId ?: return "Inicia sesión en tu cuenta local primero."
        val status = withContext(Dispatchers.IO) { repo.syncStatus(id) }
        if (status.firebaseUid == null) return "Esta cuenta local todavía no está vinculada a un respaldo."
        if (status.linkState in setOf("DELETE_PENDING", "CLOUD_DATA_DELETED", "FIREBASE_DELETED")) {
            return "Primero termina el proceso de eliminación de la cuenta vinculada."
        }
        ProgressSyncWorker.enqueue(getApplication(), id)
        return "Reintentando el respaldo. Los cambios siguen guardados en este dispositivo."
    }

    private suspend fun refreshSyncStatus(localUserId: Long) {
        _syncStatus.value = withContext(Dispatchers.IO) { repo.syncStatus(localUserId) }
    }

    fun skipLesson(lesson: Lesson) = update { it.afterSkippingLesson(lesson.id) }

    fun skipSection(lesson: Lesson) = update {
        it.afterSkippingLesson(lesson.id).copy(skippedSections = it.skippedSections + lesson.categoryId)
    }

    fun completeLesson(lesson: Lesson, result: ChallengeResult) = update(totalLessons = content.lessons.size, revealNewAchievements = true) {
        it.afterLesson(lesson.id, lesson.categoryId, lesson.words.map { w -> w.id }, result)
    }

    fun completeDaily(result: ChallengeResult) = update { it.afterDaily(result) }

    fun recordChallenge(result: ChallengeResult) = update {
        it.afterChallenge(result)
    }

    fun completeGameSection(sectionId: String, result: ChallengeResult) = update {
        it.afterGameSection(sectionId, result)
    }

    fun completeStory(storyId: String, points: Int) = update { it.afterStory(storyId, points) }

    fun recordSpoken(points: Int = 5) = update { it.afterSpoken(points) }

    fun recordMemorama(points: Int, won: Boolean) = update { it.afterMemorama(points, won) }

    fun storyXPReward(storyId: String, basePoints: Int): Int = if (storyId in _progress.value.storiesDone) basePoints / 3 else basePoints

    fun purchaseSkin(character: mx.zentemi.yuhmu.model.AppCharacter): Boolean {
        val p = _progress.value
        if (character.id in p.ownedSkins || p.coins < character.price) return false
        update { it.copy(coins = it.coins - character.price, ownedSkins = it.ownedSkins + character.id) }
        return true
    }

    override fun onCleared() {
        audio.release()
        super.onCleared()
    }
}
