package mx.zentemi.yuhmu

import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

internal fun appCheckProvider() = DebugAppCheckProviderFactory.getInstance()
