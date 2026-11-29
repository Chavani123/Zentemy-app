package mx.zentemi.yuhmu

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck

/** Inicializa Firebase solo cuando existe google-services.json; sin él la app conserva modo local. */
object FirebaseBootstrap {
    fun initialize(context: Context): Boolean {
        val app = FirebaseApp.getApps(context).firstOrNull() ?: FirebaseApp.initializeApp(context) ?: return false
        FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(appCheckProvider())
        return true
    }
}
