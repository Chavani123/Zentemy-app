package mx.zentemi.yuhmu.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/** Drena la cola local solo con conexión; cada evento se confirma en SQLite tras el acuse remoto. */
class ProgressSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val localUserId = inputData.getLong(KEY_LOCAL_USER_ID, -1L)
        if (localUserId < 1L) return Result.failure()
        val repository = ProgressRepository(applicationContext)
        val status = repository.syncStatus(localUserId)
        if (status.linkState in setOf("DELETE_PENDING", "CLOUD_DATA_DELETED", "FIREBASE_DELETED")) return Result.success()
        val expectedUid = status.firebaseUid ?: return Result.success()
        val app = FirebaseApp.getApps(applicationContext).firstOrNull() ?: return Result.retry()
        if (FirebaseAuth.getInstance(app).currentUser?.uid != expectedUid) {
            repository.recordSyncFailure(localUserId, emptyList(), "Vuelve a iniciar sesión con la cuenta adulta vinculada para sincronizar.", expectedUid)
            return Result.success()
        }

        return try {
            val client = FirebaseSyncClient(app)
            repeat(MAX_BATCHES_PER_RUN) {
                if (!repository.hasActiveLink(localUserId, expectedUid)) return Result.success()
                val batch = repository.pendingSyncEvents(localUserId, MAX_BATCH_SIZE)
                if (batch.isEmpty()) return Result.success()
                client.upload(expectedUid, batch)
                repository.markSyncEventsDone(localUserId, batch.map { it.eventId }, expectedUid)
            }
            if (repository.syncStatus(localUserId).pendingCount == 0) Result.success() else Result.retry()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val pending = repository.pendingSyncEvents(localUserId, MAX_BATCH_SIZE)
            repository.recordSyncFailure(localUserId, pending.map { it.eventId }, e.message ?: "Fallo al sincronizar", expectedUid)
            if (e is FirebaseFirestoreException && e.code in NON_RETRYABLE_CODES) Result.failure() else Result.retry()
        }
    }

    companion object {
        private const val KEY_LOCAL_USER_ID = "local_user_id"
        private const val MAX_BATCHES_PER_RUN = 5
        private const val MAX_BATCH_SIZE = 10
        private val NON_RETRYABLE_CODES = setOf(
            FirebaseFirestoreException.Code.UNAUTHENTICATED,
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
            FirebaseFirestoreException.Code.FAILED_PRECONDITION,
            FirebaseFirestoreException.Code.INVALID_ARGUMENT
        )

        fun enqueue(context: Context, localUserId: Long) {
            val request = OneTimeWorkRequestBuilder<ProgressSyncWorker>()
                .setInputData(Data.Builder().putLong(KEY_LOCAL_USER_ID, localUserId).build())
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "zentemi-progress-sync-$localUserId",
            ExistingWorkPolicy.APPEND_OR_REPLACE,
                request
            )
        }
    }
}
