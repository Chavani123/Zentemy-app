package mx.zentemi.yuhmu.data

import android.database.sqlite.SQLiteDatabase
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowLooper
import mx.zentemi.yuhmu.data.db.YuhmuDatabase
import mx.zentemi.yuhmu.model.User
import mx.zentemi.yuhmu.viewmodel.YuhmuViewModel
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ProgressRepositoryPersistenceTest {
    private fun cleanDatabase(): android.content.Context {
        val context = RuntimeEnvironment.getApplication()
        deleteFixture(context)
        return context
    }

    private fun deleteFixture(context: android.content.Context) {
        val helper = YuhmuDatabase.get(context)
        // El singleton puede conservar el contexto del caso anterior bajo Robolectric.
        val file = File(helper.writableDatabase.path)
        helper.close()
        SQLiteDatabase.deleteDatabase(file)
    }

    private fun insertUser(context: android.content.Context) {
        val db = YuhmuDatabase.get(context).writableDatabase
        db.execSQL("INSERT INTO users(username, display_name, avatar, password_hash, recovery_hash, created_at) VALUES ('tester', 'Explorador', 'jar', 'hash', 'recovery', 1)")
        db.execSQL("INSERT INTO user_progress(user_id) VALUES (1)")
    }

    @Test fun saveAndLoadKeepsSpokenWordsStoriesAndAttemptCountsWithoutDuplicates() {
        val context = cleanDatabase()
        val helper = YuhmuDatabase.get(context)
        val db = helper.writableDatabase
        insertUser(context)

        val repository = ProgressRepository(context)
        val progress = UserProgress(
            points = 30,
            coins = 12,
            spokenWords = 17,
            attemptedLessons = setOf("lesson-1"),
            lessonAttemptCounts = mapOf("lesson-1" to 4),
            storiesDone = setOf("story-1")
        )
        repository.save(1L, progress, UserProgress())
        repository.save(1L, progress, progress)

        val restored = repository.load(1L)
        assertEquals(30, restored.points)
        assertEquals(12, restored.coins)
        assertEquals(17, restored.spokenWords)
        assertEquals(progress.timeZoneId, restored.timeZoneId)
        assertEquals(setOf("story-1"), restored.storiesDone)
        assertEquals(setOf("lesson-1"), restored.attemptedLessons)
        assertEquals(mapOf("lesson-1" to 4), restored.lessonAttemptCounts)
        assertEquals(1, db.rawQuery("SELECT COUNT(*) FROM completed_stories WHERE user_id=1", null).use { c -> c.moveToFirst(); c.getInt(0) })
        deleteFixture(context)
    }

    @Test fun linkedProgressQueuesSnapshotAndDeltaUntilEachAcknowledgement() {
        val context = cleanDatabase()
        insertUser(context)
        val repository = ProgressRepository(context)
        val baseline = UserProgress(name = "Explorador", points = 20, coins = 5)
        assertEquals(true, repository.linkFirebaseAccount(1, "firebase-uid", baseline))
        val snapshot = repository.pendingSyncEvents(1).single()
        assertEquals("progress_snapshot", snapshot.eventType)

        val updated = baseline.copy(points = 35, coins = 8, learnedWordIds = setOf("word-1"))
        repository.save(1, updated, baseline)
        val events = repository.pendingSyncEvents(1)
        assertEquals(listOf("progress_snapshot", "progress_delta"), events.map { it.eventType })
        assertEquals(2, repository.syncStatus(1).pendingCount)

        repository.markSyncEventsDone(1, listOf(snapshot.eventId))
        repository.markSyncEventsDone(1, listOf(snapshot.eventId))
        assertEquals(1, repository.syncStatus(1).pendingCount)
        repository.markSyncEventsDone(1, listOf(events.last().eventId))
        val synced = repository.syncStatus(1)
        assertEquals(0, synced.pendingCount)
        assertEquals("LINKED", synced.linkState)
        assertEquals(true, synced.lastSuccessAt != null)

        deleteFixture(context)
    }

    @Test fun logoutSaveCheckCanRetryAnUncommittedProgressUpdate() {
        val context = cleanDatabase()
        insertUser(context)
        val repository = ProgressRepository(context)
        val db = YuhmuDatabase.get(context).writableDatabase
        repository.save(1, UserProgress(points = 10), UserProgress())
        val store = ViewModelStore()
        try {
            val factory = ViewModelProvider.AndroidViewModelFactory.getInstance(RuntimeEnvironment.getApplication())
            val vm = ViewModelProvider(store, factory)[YuhmuViewModel::class.java]
            vm.bindUser(User(1, "tester", "Explorador", "jar", 1))
            runBlocking {
                withTimeout(5_000) {
                    while (vm.progress.value.points != 10) {
                        ShadowLooper.idleMainLooper()
                        delay(10)
                    }
                }
            }

            db.execSQL("CREATE TRIGGER reject_save BEFORE UPDATE ON user_progress BEGIN SELECT RAISE(ABORT, 'Test save failure'); END")
            vm.recordSpoken(5)
            vm.recordSpoken(5)
            assertEquals(false, runBlocking { withTimeout(5_000) { vm.awaitProgressWrites() } })
            assertEquals(10, repository.load(1).points)

            db.execSQL("DROP TRIGGER reject_save")
            assertEquals(true, runBlocking { withTimeout(5_000) { vm.awaitProgressWrites() } })
            val saved = repository.load(1)
            assertEquals(20, saved.points)
            assertEquals(2, saved.spokenWords)
        } finally {
            store.clear()
            deleteFixture(context)
        }
    }

    @Test fun cloudRecoveryReusesTheSameProfileAndDoesNotUploadTheDownloadedProgress() {
        val context = cleanDatabase()
        val auth = AuthRepository(context)
        val repository = ProgressRepository(context)
        val backup = UserProgress(
            name = "Perfil recuperado",
            points = 60,
            coins = 15,
            bestStreak = 3,
            completedLessons = mapOf("lesson-1" to 3),
            learnedWordIds = setOf("word-1"),
            storiesDone = setOf("story-1"),
            badges = setOf("badge-1")
        )
        try {
            assertEquals(true, auth.restoreCloudProfile("other-uid", null) is AuthResult.Failure)
            val first = (auth.restoreCloudProfile("owner-uid", backup) as AuthResult.Success).user
            val reopened = (auth.restoreCloudProfile("owner-uid", backup) as AuthResult.Success).user
            assertEquals(first.id, reopened.id)
            assertEquals(true, first.usesCloudLogin)
            val stored = repository.load(first.id)
            assertEquals(backup.points, stored.points)
            assertEquals(backup.completedLessons, stored.completedLessons)
            assertEquals(backup.learnedWordIds, stored.learnedWordIds)
            assertEquals(backup.storiesDone, stored.storiesDone)
            assertEquals(backup.badges, stored.badges)
            assertEquals(0, repository.syncStatus(first.id).pendingCount)
            assertEquals(true, auth.restoreCloudProfile("other-uid", null) is AuthResult.Failure)
        } finally {
            deleteFixture(context)
        }
    }

    @Test fun unlinkKeepsProgressAndMakesARestoredProfileUsableLocally() {
        val context = cleanDatabase()
        val auth = AuthRepository(context)
        val progress = ProgressRepository(context)
        val uid = "backup-uid"
        val backup = UserProgress(name = "Aprendiz", points = 40, coins = 12, badges = setOf("first_lesson"))
        try {
            val profile = (auth.restoreCloudProfile(uid, backup) as AuthResult.Success).user
            val updated = backup.copy(points = 58, learnedWordIds = setOf("palabra"))
            progress.save(profile.id, updated, backup)
            val eventId = progress.pendingSyncEvents(profile.id).single().eventId

            assertEquals(true, auth.unlinkFirebaseAccount(profile.id, uid, "", "") is AuthResult.Failure)
            assertEquals(uid, progress.syncStatus(profile.id).firebaseUid)
            assertEquals(true, auth.unlinkFirebaseAccount(profile.id, "different-uid", "aprendiz", "OtraClave123") is AuthResult.Failure)

            val result = auth.unlinkFirebaseAccount(profile.id, uid, "aprendiz", "OtraClave123") as AuthResult.Success
            assertEquals(profile.id, result.user.id)
            assertEquals(false, result.user.usesCloudLogin)
            assertEquals(true, auth.verifyLocalPassword(profile.id, "OtraClave123"))
            assertEquals(true, !result.recoveryCode.isNullOrEmpty())
            assertEquals(null, progress.syncStatus(profile.id).firebaseUid)
            assertEquals(0, progress.syncStatus(profile.id).pendingCount)
            val local = progress.load(profile.id)
            assertEquals(updated.points, local.points)
            assertEquals(updated.learnedWordIds, local.learnedWordIds)
            assertEquals(updated.badges, local.badges)

            progress.markSyncEventsDone(profile.id, listOf(eventId), uid)
            progress.recordSyncFailure(profile.id, listOf(eventId), "Trabajo anterior", uid)
            assertEquals(null, progress.syncStatus(profile.id).lastError)
            assertEquals(null, progress.syncStatus(profile.id).lastSuccessAt)
        } finally {
            deleteFixture(context)
        }
    }
}
