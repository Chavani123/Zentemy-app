package mx.zentemi.yuhmu.data

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import mx.zentemi.yuhmu.data.db.YuhmuDatabase
import java.util.UUID

data class PendingSyncEvent(val eventId: String, val eventType: String, val payloadJson: String, val attempts: Int)
data class SyncStatus(val firebaseUid: String?, val pendingCount: Int, val lastSuccessAt: Long?, val lastError: String?, val linkState: String? = null)

/** Persiste el progreso por usuario (todas las consultas se filtran por user_id: aislamiento de datos). */
class ProgressRepository(context: Context) {
    private val helper = YuhmuDatabase.get(context.applicationContext)
    private val json = Json { encodeDefaults = true }

    fun load(userId: Long): UserProgress {
        val db = helper.readableDatabase
        val args = arrayOf(userId.toString())
        var p = UserProgress()
        db.rawQuery(
            "SELECT points, coins, streak, best_streak, last_active_day, daily_day, daily_count, games_played, memorama_wins, perfect_challenges, spoken_words, time_zone_id FROM user_progress WHERE user_id = ?",
            args
        ).use { c ->
            if (c.moveToFirst()) {
                p = p.copy(
                    points = c.getInt(0), coins = c.getInt(1), streak = c.getInt(2), bestStreak = c.getInt(3),
                    lastActiveDay = if (c.isNull(4)) null else c.getString(4),
                    dailyDay = if (c.isNull(5)) null else c.getString(5),
                    dailyCount = c.getInt(6), gamesPlayed = c.getInt(7),
                    memoramaWins = c.getInt(8), perfectChallenges = c.getInt(9), spokenWords = c.getInt(10), timeZoneId = c.getString(11)
                )
            }
        }
        val lessons = db.rawQuery("SELECT lesson_id, stars FROM lesson_progress WHERE user_id = ?", args).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getInt(1)) }
        }
        val words = db.rawQuery("SELECT word_id FROM learned_words WHERE user_id = ?", args).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }
        val badges = db.rawQuery("SELECT badge_id FROM badges WHERE user_id = ?", args).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }
        val skipped = db.rawQuery("SELECT lesson_id FROM skipped_lessons WHERE user_id = ?", args).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }
        val skippedSections = db.rawQuery("SELECT section_id FROM skipped_sections WHERE user_id = ?", args).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }
        val ownedSkins = db.rawQuery("SELECT skin_id FROM owned_skins WHERE user_id = ?", args).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }.ifEmpty { setOf("jar") }
        }
        val completedGameSections = db.rawQuery("SELECT section_id FROM completed_game_sections WHERE user_id = ?", args).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }
        val stories = db.rawQuery("SELECT story_id FROM completed_stories WHERE user_id = ?", args).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }
        val attempts = db.rawQuery("SELECT lesson_id, attempts FROM lesson_attempts WHERE user_id = ?", args).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getInt(1)) }
        }
        return p.copy(completedLessons = lessons, skippedLessons = skipped, skippedSections = skippedSections,
            learnedWordIds = words, badges = badges, ownedSkins = ownedSkins,
            attemptedLessons = attempts.keys, lessonAttemptCounts = attempts,
            completedGameSections = completedGameSections, storiesDone = stories)
    }

    fun save(userId: Long, p: UserProgress, previous: UserProgress, eventId: String = UUID.randomUUID().toString()) {
        val db = helper.writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            db.execSQL("UPDATE users SET display_name = ?, avatar = ? WHERE id = ?", arrayOf<Any?>(p.name, p.selectedAvatar, userId))
            db.execSQL(
                "UPDATE user_progress SET points = ?, coins = ?, streak = ?, best_streak = ?, last_active_day = ?, daily_day = ?, daily_count = ?, games_played = ?, memorama_wins = ?, perfect_challenges = ?, spoken_words = ?, time_zone_id = ? WHERE user_id = ?",
                arrayOf<Any?>(
                    p.points, p.coins, p.streak, p.bestStreak, p.lastActiveDay, p.dailyDay,
                    p.dailyCount, p.gamesPlayed, p.memoramaWins, p.perfectChallenges, p.spokenWords, p.timeZoneId, userId
                )
            )
            p.ownedSkins.forEach { skin -> db.execSQL("INSERT OR IGNORE INTO owned_skins(user_id, skin_id) VALUES (?,?)", arrayOf<Any?>(userId, skin)) }
            p.completedGameSections.forEach { section ->
                db.execSQL("INSERT OR IGNORE INTO completed_game_sections(user_id, section_id, completed_at) VALUES (?,?,?)",
                    arrayOf<Any?>(userId, section, now))
            }
            db.execSQL("INSERT OR IGNORE INTO sync_metadata(local_user_id, last_success_at, last_error) VALUES (?, NULL, NULL)", arrayOf<Any?>(userId))
            val isLinked = db.rawQuery("SELECT 1 FROM account_links WHERE local_user_id = ?", arrayOf(userId.toString())).use { it.moveToFirst() }
            if (isLinked) {
                val delta = progressDelta(previous, p)
                if (p != previous && delta != ProgressDelta()) {
                    val event = ProgressSyncEvent(eventId = eventId, createdAt = now, delta = delta)
                    db.execSQL(
                        "INSERT OR IGNORE INTO pending_sync_events(event_id, local_user_id, event_type, payload_json, created_at) VALUES (?,?,?,?,?)",
                        arrayOf<Any?>(eventId, userId, event.eventType, json.encodeToString(event), now)
                    )
                }
            }
            p.storiesDone.forEach { story ->
                db.execSQL("INSERT OR IGNORE INTO completed_stories(user_id, story_id, completed_at) VALUES (?,?,?)",
                    arrayOf<Any?>(userId, story, now))
            }
            p.attemptedLessons.forEach { lesson ->
                db.execSQL("INSERT OR IGNORE INTO lesson_attempts(user_id, lesson_id, attempts, best_stars) VALUES (?,?,?,?)",
                    arrayOf<Any?>(userId, lesson, p.lessonAttemptCounts[lesson] ?: 1, p.completedLessons[lesson] ?: 0))
                db.execSQL("UPDATE lesson_attempts SET attempts = MAX(attempts, ?), best_stars = MAX(best_stars, ?) WHERE user_id = ? AND lesson_id = ?",
                    arrayOf<Any?>(p.lessonAttemptCounts[lesson] ?: 1, p.completedLessons[lesson] ?: 0, userId, lesson))
            }
            p.completedLessons.forEach { (lesson, stars) ->
                db.execSQL(
                    "INSERT OR IGNORE INTO lesson_progress(user_id, lesson_id, stars, completed_at) VALUES (?,?,?,?)",
                    arrayOf<Any?>(userId, lesson, stars.coerceIn(1, 3), now)
                )
                db.execSQL(
                    "UPDATE lesson_progress SET stars = ? WHERE user_id = ? AND lesson_id = ?",
                    arrayOf<Any?>(stars.coerceIn(1, 3), userId, lesson)
                )
            }
            // Si el usuario vuelve a una unidad saltada y la completa, deja de figurar como omitida.
            p.completedLessons.keys.forEach { lesson ->
                db.execSQL(
                    "DELETE FROM skipped_lessons WHERE user_id = ? AND lesson_id = ?",
                    arrayOf<Any?>(userId, lesson)
                )
            }
            p.skippedLessons.forEach { lesson ->
                db.execSQL(
                    "INSERT OR IGNORE INTO skipped_lessons(user_id, lesson_id, skipped_at) VALUES (?,?,?)",
                    arrayOf<Any?>(userId, lesson, now)
                )
            }
            p.skippedSections.forEach { section ->
                db.execSQL("INSERT OR IGNORE INTO skipped_sections(user_id, section_id, skipped_at) VALUES (?,?,?)", arrayOf<Any?>(userId, section, now))
            }
            val persistedSections = db.rawQuery("SELECT section_id FROM skipped_sections WHERE user_id = ?", arrayOf(userId.toString())).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0)) }
            }
            (persistedSections - p.skippedSections).forEach { section ->
                db.execSQL("DELETE FROM skipped_sections WHERE user_id = ? AND section_id = ?", arrayOf<Any?>(userId, section))
            }
            p.learnedWordIds.forEach {
                db.execSQL(
                    "INSERT OR IGNORE INTO learned_words(user_id, word_id, learned_at) VALUES (?,?,?)",
                    arrayOf<Any?>(userId, it, now)
                )
            }
            p.badges.forEach {
                db.execSQL(
                    "INSERT OR IGNORE INTO badges(user_id, badge_id, earned_at) VALUES (?,?,?)",
                    arrayOf<Any?>(userId, it, now)
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Vincula una cuenta remota y deja un respaldo inicial en la cola antes de subirlo. */
    fun linkFirebaseAccount(userId: Long, firebaseUid: String, progress: UserProgress): Boolean {
        val db = helper.writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            val existing = db.rawQuery("SELECT firebase_uid FROM account_links WHERE local_user_id = ?", arrayOf(userId.toString())).use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
            if (existing != null) {
                db.setTransactionSuccessful()
                return existing == firebaseUid
            }
            db.execSQL(
                "INSERT INTO account_links(local_user_id, firebase_uid, link_state, linked_at) VALUES (?,?, 'PENDING_BACKUP', ?)",
                arrayOf<Any?>(userId, firebaseUid, now)
            )
            db.execSQL(
                "INSERT OR IGNORE INTO sync_metadata(local_user_id, last_success_at, last_error) VALUES (?, NULL, NULL)",
                arrayOf<Any?>(userId)
            )
            save(userId, progress, progress)
            val hasEvents = db.rawQuery("SELECT 1 FROM pending_sync_events WHERE local_user_id = ? LIMIT 1", arrayOf(userId.toString())).use { it.moveToFirst() }
            if (!hasEvents) {
                val eventId = UUID.randomUUID().toString()
                val event = ProgressSyncEvent(eventId, "progress_snapshot", now, snapshot = progress)
                db.execSQL(
                    "INSERT OR IGNORE INTO pending_sync_events(event_id, local_user_id, event_type, payload_json, created_at) VALUES (?,?,?,?,?)",
                    arrayOf<Any?>(eventId, userId, event.eventType, json.encodeToString(event), now)
                )
            }
            db.setTransactionSuccessful()
            return true
        } catch (_: SQLiteConstraintException) {
            return false
        } finally {
            db.endTransaction()
        }
    }

    fun syncStatus(userId: Long): SyncStatus {
        val db = helper.readableDatabase
        val (uid, linkState) = db.rawQuery("SELECT firebase_uid, link_state FROM account_links WHERE local_user_id = ?", arrayOf(userId.toString())).use { c ->
            if (c.moveToFirst()) c.getString(0) to c.getString(1) else null to null
        }
        val pending = db.rawQuery("SELECT COUNT(*) FROM pending_sync_events WHERE local_user_id = ?", arrayOf(userId.toString())).use { c ->
            if (c.moveToFirst()) c.getInt(0) else 0
        }
        val (syncedAt, error) = db.rawQuery("SELECT last_success_at, last_error FROM sync_metadata WHERE local_user_id = ?", arrayOf(userId.toString())).use { c ->
            if (c.moveToFirst()) (if (c.isNull(0)) null else c.getLong(0)) to (if (c.isNull(1)) null else c.getString(1)) else null to null
        }
        return SyncStatus(uid, pending, syncedAt, error, linkState)
    }

    fun markAccountLinkState(userId: Long, state: String) {
        helper.writableDatabase.execSQL("UPDATE account_links SET link_state = ? WHERE local_user_id = ?", arrayOf<Any?>(state, userId))
    }

    fun pendingSyncEvents(userId: Long, limit: Int = 50): List<PendingSyncEvent> =
        helper.readableDatabase.rawQuery(
            "SELECT event_id, event_type, payload_json, attempts FROM pending_sync_events WHERE local_user_id = ? ORDER BY created_at, event_id LIMIT ?",
            arrayOf(userId.toString(), limit.coerceIn(1, 100).toString())
        ).use { c -> buildList { while (c.moveToNext()) add(PendingSyncEvent(c.getString(0), c.getString(1), c.getString(2), c.getInt(3))) } }

    internal fun hasActiveLink(userId: Long, expectedUid: String): Boolean =
        helper.readableDatabase.rawQuery(
            "SELECT 1 FROM account_links WHERE local_user_id = ? AND firebase_uid = ? AND link_state IN ('LINKED', 'PENDING_BACKUP')",
            arrayOf(userId.toString(), expectedUid)
        ).use { it.moveToFirst() }

    fun markSyncEventsDone(userId: Long, eventIds: List<String>, expectedUid: String? = null) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            if (expectedUid != null && !hasActiveLink(userId, expectedUid)) return
            eventIds.forEach { id -> db.execSQL("DELETE FROM pending_sync_events WHERE local_user_id = ? AND event_id = ?", arrayOf<Any?>(userId, id)) }
            db.execSQL("UPDATE account_links SET link_state = 'LINKED', verified_at = ? WHERE local_user_id = ? AND link_state NOT IN ('DELETE_PENDING', 'CLOUD_DATA_DELETED', 'FIREBASE_DELETED')", arrayOf<Any?>(System.currentTimeMillis(), userId))
            db.execSQL("UPDATE sync_metadata SET last_success_at = ?, last_error = NULL WHERE local_user_id = ?", arrayOf<Any?>(System.currentTimeMillis(), userId))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun recordSyncFailure(userId: Long, eventIds: List<String>, message: String, expectedUid: String? = null) {
        val db = helper.writableDatabase
        db.beginTransaction()
        try {
            if (expectedUid != null && !hasActiveLink(userId, expectedUid)) return
            eventIds.forEach { id -> db.execSQL("UPDATE pending_sync_events SET attempts = attempts + 1, last_error = ? WHERE local_user_id = ? AND event_id = ?", arrayOf<Any?>(message.take(240), userId, id)) }
            db.execSQL("INSERT OR IGNORE INTO sync_metadata(local_user_id) VALUES (?)", arrayOf<Any?>(userId))
            db.execSQL("UPDATE sync_metadata SET last_error = ? WHERE local_user_id = ?", arrayOf<Any?>(message.take(240), userId))
            db.setTransactionSuccessful()
        } finally { db.endTransaction() }
    }

    fun reset(userId: Long) {
        val db = helper.writableDatabase
        var now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            val latestPendingEvent = db.rawQuery(
                "SELECT MAX(created_at) FROM pending_sync_events WHERE local_user_id = ?", arrayOf(userId.toString())
            ).use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else 0L }
            now = maxOf(now, latestPendingEvent + 1L)
            listOf("lesson_progress", "lesson_attempts", "skipped_lessons", "skipped_sections", "completed_game_sections", "completed_stories", "learned_words", "badges").forEach {
                db.execSQL("DELETE FROM $it WHERE user_id = ?", arrayOf<Any?>(userId))
            }
            db.execSQL(
                "UPDATE user_progress SET points = 0, coins = 0, streak = 0, best_streak = 0, last_active_day = NULL, daily_day = NULL, daily_count = 0, games_played = 0, memorama_wins = 0, perfect_challenges = 0, spoken_words = 0 WHERE user_id = ?",
                arrayOf<Any?>(userId)
            )
            db.execSQL("DELETE FROM owned_skins WHERE user_id = ? AND skin_id != 'jar'", arrayOf<Any?>(userId))
            db.execSQL("UPDATE users SET avatar = 'jar' WHERE id = ?", arrayOf<Any?>(userId))
            val linkedUid = db.rawQuery("SELECT firebase_uid FROM account_links WHERE local_user_id = ?", arrayOf(userId.toString())).use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
            if (linkedUid != null) {
                val eventId = UUID.randomUUID().toString()
                val (name, timeZoneId) = db.rawQuery(
                    "SELECT users.display_name, user_progress.time_zone_id FROM users JOIN user_progress ON user_progress.user_id = users.id WHERE users.id = ?",
                    arrayOf(userId.toString())
                ).use { c -> if (c.moveToFirst()) c.getString(0) to c.getString(1) else "Explorador" to "UTC" }
                val resetProgress = UserProgress(name = name, selectedAvatar = "jar", timeZoneId = timeZoneId)
                val event = ProgressSyncEvent(eventId, "progress_reset", now, snapshot = resetProgress)
                db.execSQL(
                    "INSERT INTO pending_sync_events(event_id, local_user_id, event_type, payload_json, created_at) VALUES (?,?,?,?,?)",
                    arrayOf<Any?>(eventId, userId, event.eventType, json.encodeToString(event), now)
                )
                db.execSQL("INSERT OR IGNORE INTO sync_metadata(local_user_id) VALUES (?)", arrayOf<Any?>(userId))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
