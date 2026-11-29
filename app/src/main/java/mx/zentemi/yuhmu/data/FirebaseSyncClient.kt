package mx.zentemi.yuhmu.data

import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Respalda SQLite en el plan gratuito usando Firestore y reglas por UID, sin Cloud Functions. */
class FirebaseSyncClient(private val app: FirebaseApp) {
    private val firestore = FirebaseFirestore.getInstance(app)
    private val auth = FirebaseAuth.getInstance(app)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private fun progressRef(uid: String) = firestore.collection("users").document(uid)
        .collection("data").document("progress")

    private fun eventsRef(uid: String) = firestore.collection("users").document(uid)
        .collection("syncEvents")

    private fun dailyRef(uid: String, day: String) = firestore.collection("users").document(uid)
        .collection("dailyCompletions").document(day)

    suspend fun upload(uid: String, events: List<PendingSyncEvent>) {
        require(events.isNotEmpty() && events.size <= MAX_BATCH)
        val progress = progressRef(uid)
        events.forEach { pending ->
            check(auth.currentUser?.uid == uid) { "Vuelve a iniciar sesión con la cuenta vinculada." }
            val event = json.decodeFromString<ProgressSyncEvent>(pending.payloadJson)
            require(event.eventId == pending.eventId && event.eventType == pending.eventType)
            val receipt = eventsRef(uid).document(event.eventId)
            val dailyDay = event.delta.dailyDay?.takeIf { event.delta.dailyCount > 0 }
            val daily = dailyDay?.let { dailyRef(uid, it) }
            firestore.runTransaction { tx ->
                val receiptSnapshot = tx.get(receipt)
                if (receiptSnapshot.exists()) return@runTransaction false
                val cloudDoc = tx.get(progress)
                val current = (cloudDoc.getString("json")?.let { json.decodeFromString<UserProgress>(it) }) ?: UserProgress()
                val dailyCounted = daily?.let { tx.get(it).exists() } ?: false
                val next = when (event.eventType) {
                    "progress_snapshot" -> {
                        val initial = requireNotNull(event.snapshot)
                        if (cloudDoc.exists()) mergeRestoredProgress(current, initial).copy(
                            name = if (current.name == UserProgress().name) initial.name else current.name
                        ) else initial
                    }
                    "progress_reset" -> requireNotNull(event.snapshot)
                    "progress_delta" -> applyCloudDelta(current, event.delta, !dailyCounted)
                    else -> error("Tipo de sincronización desconocido.")
                }
                tx.set(progress, mapOf("json" to json.encodeToString(next), "schema" to SCHEMA_VERSION,
                    "updatedAt" to FieldValue.serverTimestamp()))
                tx.set(receipt, mapOf("eventId" to event.eventId, "eventType" to event.eventType,
                    "createdAt" to event.createdAt, "processedAt" to FieldValue.serverTimestamp()))
                if (daily != null && !dailyCounted) tx.set(daily, mapOf("day" to dailyDay,
                    "createdAt" to FieldValue.serverTimestamp()))
                true
            }.await()
        }
    }

    suspend fun downloadExisting(expectedUid: String): UserProgress? {
        check(auth.currentUser?.uid == expectedUid)
        val snapshot = progressRef(expectedUid).get(Source.SERVER).await()
        if (!snapshot.exists()) return null
        val raw = requireNotNull(snapshot.getString("json")) { "El respaldo está incompleto." }
        return json.decodeFromString(raw)
    }

    private companion object {
        const val MAX_BATCH = 10
        const val SCHEMA_VERSION = 1
    }
}
