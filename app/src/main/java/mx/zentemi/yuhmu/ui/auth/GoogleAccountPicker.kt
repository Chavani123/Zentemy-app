package mx.zentemi.yuhmu.ui.auth

import android.content.Context
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.google.firebase.auth.AuthCredential
import com.google.firebase.auth.GoogleAuthProvider

// Este recurso existe solo cuando google-services.json incluye el cliente OAuth web.
private fun googleClientId(context: Context): String? {
    val resourceId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
    return if (resourceId != 0) context.getString(resourceId).takeIf { it.isNotBlank() } else null
}

internal fun isGoogleSignInConfigured(context: Context): Boolean = googleClientId(context) != null

internal suspend fun pickGoogleAccount(context: Context, onError: (String) -> Unit): AuthCredential? {
    val clientId = googleClientId(context) ?: return null
    return try {
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(GetSignInWithGoogleOption.Builder(clientId).build())
            .build()
        val result = CredentialManager.create(context).getCredential(context, request).credential
        if (result is CustomCredential &&
            result.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val token = GoogleIdTokenCredential.createFrom(result.data).idToken
            GoogleAuthProvider.getCredential(token, null)
        } else {
            onError("No se pudo obtener la credencial de Google.")
            null
        }
    } catch (_: GetCredentialCancellationException) {
        null
    } catch (_: NoCredentialException) {
        onError("Agrega una cuenta de Google al celular y vuelve a intentarlo.")
        null
    } catch (_: GetCredentialException) {
        onError("No se pudo abrir Google. Revisa la conexión y la configuración del inicio con Google.")
        null
    } catch (_: GoogleIdTokenParsingException) {
        onError("No se pudo leer la credencial de Google. Inténtalo de nuevo.")
        null
    }
}
