package mx.zentemi.yuhmu.data

import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

class FirebaseAccountDeletionException(message: String, val cloudDataDeleted: Boolean, cause: Throwable? = null) : Exception(message, cause)

/** Acceso Firebase con correo del padre/tutor; no sustituye la cuenta local de Zentemi. */
class FirebaseAccountRepository(private val app: FirebaseApp) {
    private val auth = FirebaseAuth.getInstance(app)
    private val firestore = FirebaseFirestore.getInstance(app)

    suspend fun createGuardianAccount(email: String, password: String): Exception? {
        auth.setLanguageCode("es-MX")
        val result = auth.createUserWithEmailAndPassword(email.trim(), password).await()
        val user = result.user ?: error("Firebase no devolvió la cuenta creada.")
        return try {
            user.sendEmailVerification().await()
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e
        }
    }

    /** Reenvía el correo de verificación de una cuenta adulta ya creada. */
    suspend fun resendGuardianVerification(email: String, password: String): Boolean {
        auth.setLanguageCode("es-MX")
        val user = signInGuardian(email, password)
        return try {
            user.reload().await()
            val current = auth.currentUser ?: error("No se pudo recuperar la sesión de Firebase.")
            if (current.isEmailVerified) return true
            current.sendEmailVerification().await()
            false
        } finally {
            auth.signOut()
        }
    }

    suspend fun signInGuardian(email: String, password: String): FirebaseUser =
        auth.signInWithEmailAndPassword(email.trim(), password).await().user
            ?: error("Firebase no devolvió la cuenta iniciada.")

    suspend fun signInWithGoogle(credential: AuthCredential): FirebaseUser =
        auth.signInWithCredential(credential).await().user
            ?: error("No se pudo iniciar sesión con Google.")

    suspend fun verifyForBackup(expectedUid: String): FirebaseUser? {
        val user = reloadCurrentGuardian()
        check(user.uid == expectedUid)
        if (!user.isEmailVerified) return null
        user.getIdToken(true).await()
        check(auth.currentUser?.uid == expectedUid)
        return user
    }

    suspend fun reloadCurrentGuardian(): FirebaseUser {
        val user = auth.currentUser ?: error("Inicia sesión con la cuenta del padre, tutor o institución.")
        user.reload().await()
        return auth.currentUser ?: error("No se pudo verificar la sesión de Firebase.")
    }

    suspend fun sendPasswordReset(email: String) {
        auth.setLanguageCode("es-MX")
        auth.sendPasswordResetEmail(email.trim()).await()
    }

    /** Reautentica a la persona adulta, elimina sus documentos propios y después su cuenta Firebase. */
    suspend fun deleteGuardianAccount(email: String, password: String, expectedUid: String, google: AuthCredential? = null) {
        val signedIn = try { if (google == null) signInGuardian(email, password) else signInWithGoogle(google) }
        catch (e: Exception) { throw FirebaseAccountDeletionException("No se pudo iniciar sesión en Firebase.", false, e) }
        if (signedIn.uid != expectedUid) {
            auth.signOut()
            throw FirebaseAccountDeletionException("El correo no corresponde a la cuenta vinculada.", false)
        }
        val verified = try { verifyForBackup(expectedUid) }
        catch (e: Exception) { throw FirebaseAccountDeletionException("No se pudo verificar la cuenta Firebase.", false, e) }
        if (verified == null) {
            auth.signOut()
            throw FirebaseAccountDeletionException("Verifica el correo de la persona adulta antes de borrar la cuenta.", false)
        }
        try {
            deleteCloudProgress(expectedUid)
        } catch (e: Exception) {
            throw FirebaseAccountDeletionException("No se pudo borrar el respaldo remoto.", false, e)
        }
        try {
            verified.delete().await()
            auth.signOut()
        } catch (e: Exception) {
            throw FirebaseAccountDeletionException("El respaldo ya se borró, pero Firebase todavía no confirmó el cierre de la cuenta.", true, e)
        }
    }

    private suspend fun deleteCloudProgress(uid: String) {
        val root = firestore.collection("users").document(uid)
        for (collectionName in listOf("syncEvents", "dailyCompletions")) {
            val docs = root.collection(collectionName).get(Source.SERVER).await().documents
            docs.chunked(450).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
            }
        }
        root.collection("data").document("progress").delete().await()
    }

    fun signOut() = auth.signOut()
}

internal fun firebaseAccountError(error: Exception, fallback: String): String = when (error) {
    is FirebaseTooManyRequestsException -> "Firebase limitó los intentos temporalmente. Espera un momento antes de volver a intentar."
    is FirebaseNetworkException -> "No se pudo conectar con Firebase. Revisa tu conexión a Internet."
    is FirebaseFirestoreException -> when (error.code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED -> "Firestore rechazó el acceso al respaldo. Revisa las reglas y App Check en el proyecto Firebase."
        FirebaseFirestoreException.Code.UNAVAILABLE -> "Firestore no está disponible en este momento. Intenta de nuevo."
        else -> fallback
    }
    is FirebaseAuthException -> when (error.errorCode) {
        "ERROR_INVALID_EMAIL" -> "Revisa el formato del correo."
        "ERROR_INVALID_CREDENTIAL", "ERROR_WRONG_PASSWORD", "ERROR_USER_NOT_FOUND", "ERROR_INVALID_LOGIN_CREDENTIALS" ->
            "No se pudo iniciar sesión. Revisa el correo y la contraseña."
        "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL", "ERROR_CREDENTIAL_ALREADY_IN_USE" ->
            "Google y el correo corresponden a cuentas distintas en Firebase o Google aún no está vinculado. Usa el acceso original de la cuenta que tiene tu respaldo."
        "ERROR_OPERATION_NOT_ALLOWED" -> "Este método de acceso todavía no está habilitado en Firebase."
        else -> "$fallback (${error.errorCode})"
    }
    else -> fallback
}
