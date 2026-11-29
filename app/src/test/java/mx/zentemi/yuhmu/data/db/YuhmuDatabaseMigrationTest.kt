package mx.zentemi.yuhmu.data.db

import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
class YuhmuDatabaseMigrationTest {
    @Test fun versionFourUpgradeAddsSyncTablesAndPreservesExistingProgress() {
        val context = RuntimeEnvironment.getApplication()
        val dbName = "migration-v4-test.db"
        context.deleteDatabase(dbName)
        val path = context.getDatabasePath(dbName)
        path.parentFile?.mkdirs()
        val oldDb = SQLiteDatabase.openOrCreateDatabase(path, null)
        oldDb.execSQL("CREATE TABLE users(id INTEGER PRIMARY KEY)")
        oldDb.execSQL("CREATE TABLE user_progress(user_id INTEGER PRIMARY KEY, points INTEGER, coins INTEGER, streak INTEGER, best_streak INTEGER, last_active_day TEXT, daily_day TEXT, daily_count INTEGER, games_played INTEGER, memorama_wins INTEGER, perfect_challenges INTEGER)")
        oldDb.execSQL("INSERT INTO users(id) VALUES (7)")
        oldDb.execSQL("INSERT INTO user_progress VALUES (7, 420, 85, 4, 6, '2025-06-10', '2025-06-10', 2, 18, 3, 5)")
        oldDb.execSQL("CREATE TABLE lesson_progress(user_id INTEGER, lesson_id TEXT, stars INTEGER, completed_at INTEGER)")
        oldDb.execSQL("INSERT INTO lesson_progress VALUES (7, 'lesson-1', 3, 1234)")
        oldDb.execSQL("CREATE TABLE learned_words(user_id INTEGER, word_id TEXT, learned_at INTEGER)")
        oldDb.execSQL("INSERT INTO learned_words VALUES (7, 'word-1', 1235)")
        oldDb.execSQL("CREATE TABLE badges(user_id INTEGER, badge_id TEXT, earned_at INTEGER)")
        oldDb.execSQL("INSERT INTO badges VALUES (7, 'speak_10', 1236)")
        oldDb.version = 4
        oldDb.close()

        val helper = YuhmuDatabase(context, dbName)
        val upgraded = helper.writableDatabase
        assertEquals(7, upgraded.version)
        assertEquals(420, upgraded.rawQuery("SELECT points FROM user_progress WHERE user_id=7", null).use { c -> c.moveToFirst(); c.getInt(0) })
        assertEquals(85, upgraded.rawQuery("SELECT coins FROM user_progress WHERE user_id=7", null).use { c -> c.moveToFirst(); c.getInt(0) })
        assertEquals("lesson-1", upgraded.rawQuery("SELECT lesson_id FROM lesson_progress WHERE user_id=7", null).use { c -> c.moveToFirst(); c.getString(0) })
        assertEquals("word-1", upgraded.rawQuery("SELECT word_id FROM learned_words WHERE user_id=7", null).use { c -> c.moveToFirst(); c.getString(0) })
        assertEquals(10, upgraded.rawQuery("SELECT spoken_words FROM user_progress WHERE user_id=7", null).use { c -> c.moveToFirst(); c.getInt(0) })
        assertEquals(TimeZone.getDefault().id, upgraded.rawQuery("SELECT time_zone_id FROM user_progress WHERE user_id=7", null).use { c -> c.moveToFirst(); c.getString(0) })

        val addedTables = setOf("completed_stories", "account_links", "pending_sync_events", "sync_metadata")
        val found = upgraded.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }
        assertTrue(found.containsAll(addedTables))
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test fun versionFiveUpgradeAddsSpokenWordCounterAndKeepsSavedValues() {
        val context = RuntimeEnvironment.getApplication()
        val dbName = "migration-v5-test.db"
        context.deleteDatabase(dbName)
        val path = context.getDatabasePath(dbName)
        path.parentFile?.mkdirs()
        val oldDb = SQLiteDatabase.openOrCreateDatabase(path, null)
        oldDb.execSQL("CREATE TABLE users(id INTEGER PRIMARY KEY)")
        oldDb.execSQL("CREATE TABLE user_progress(user_id INTEGER PRIMARY KEY, points INTEGER, coins INTEGER, streak INTEGER, best_streak INTEGER, last_active_day TEXT, daily_day TEXT, daily_count INTEGER, games_played INTEGER, memorama_wins INTEGER, perfect_challenges INTEGER)")
        oldDb.execSQL("INSERT INTO users(id) VALUES (9)")
        oldDb.execSQL("INSERT INTO user_progress VALUES (9, 99, 12, 2, 3, NULL, NULL, 0, 4, 1, 2)")
        oldDb.execSQL("CREATE TABLE badges(user_id INTEGER, badge_id TEXT, earned_at INTEGER)")
        oldDb.execSQL("INSERT INTO badges VALUES (9, 'speak_50', 1236)")
        oldDb.version = 5
        oldDb.close()

        val helper = YuhmuDatabase(context, dbName)
        val upgraded = helper.writableDatabase
        assertEquals(7, upgraded.version)
        assertEquals(99, upgraded.rawQuery("SELECT points FROM user_progress WHERE user_id=9", null).use { c -> c.moveToFirst(); c.getInt(0) })
        assertEquals(50, upgraded.rawQuery("SELECT spoken_words FROM user_progress WHERE user_id=9", null).use { c -> c.moveToFirst(); c.getInt(0) })
        assertEquals(TimeZone.getDefault().id, upgraded.rawQuery("SELECT time_zone_id FROM user_progress WHERE user_id=9", null).use { c -> c.moveToFirst(); c.getString(0) })
        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test fun versionSixUpgradeAddsTimeZoneAndKeepsExistingCounters() {
        val context = RuntimeEnvironment.getApplication()
        val dbName = "migration-v6-test.db"
        context.deleteDatabase(dbName)
        val path = context.getDatabasePath(dbName)
        path.parentFile?.mkdirs()
        val oldDb = SQLiteDatabase.openOrCreateDatabase(path, null)
        oldDb.execSQL("CREATE TABLE users(id INTEGER PRIMARY KEY)")
        oldDb.execSQL("CREATE TABLE user_progress(user_id INTEGER PRIMARY KEY, points INTEGER, coins INTEGER, streak INTEGER, best_streak INTEGER, last_active_day TEXT, daily_day TEXT, daily_count INTEGER, games_played INTEGER, memorama_wins INTEGER, perfect_challenges INTEGER, spoken_words INTEGER)")
        oldDb.execSQL("INSERT INTO users(id) VALUES (11)")
        oldDb.execSQL("INSERT INTO user_progress VALUES (11, 210, 31, 5, 7, NULL, NULL, 0, 6, 2, 3, 42)")
        oldDb.execSQL("CREATE TABLE badges(user_id INTEGER, badge_id TEXT, earned_at INTEGER)")
        oldDb.version = 6
        oldDb.close()

        val helper = YuhmuDatabase(context, dbName)
        val upgraded = helper.writableDatabase
        assertEquals(7, upgraded.version)
        assertEquals(210, upgraded.rawQuery("SELECT points FROM user_progress WHERE user_id=11", null).use { c -> c.moveToFirst(); c.getInt(0) })
        assertEquals(42, upgraded.rawQuery("SELECT spoken_words FROM user_progress WHERE user_id=11", null).use { c -> c.moveToFirst(); c.getInt(0) })
        assertEquals(TimeZone.getDefault().id, upgraded.rawQuery("SELECT time_zone_id FROM user_progress WHERE user_id=11", null).use { c -> c.moveToFirst(); c.getString(0) })
        helper.close()
        context.deleteDatabase(dbName)
    }
}
