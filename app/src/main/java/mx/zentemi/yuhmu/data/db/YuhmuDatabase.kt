package mx.zentemi.yuhmu.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.TimeZone

/**
 * Base de datos local (SQLite). Claves foráneas activas; todas las consultas de la app son
 * parametrizadas (nunca se concatena texto del usuario en el SQL).
 */
class YuhmuDatabase internal constructor(context: Context, databaseName: String = "yuhmu.db") :
    SQLiteOpenHelper(context.applicationContext, databaseName, null, VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        SCHEMA.forEach { db.execSQL(it) }
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Las unidades saltadas se guardan por separado para no confundirlas con lecciones aprobadas.
        if (oldVersion < 2) {
            db.execSQL(
                """CREATE TABLE IF NOT EXISTS skipped_lessons (
                    user_id    INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                    lesson_id  TEXT    NOT NULL,
                    skipped_at INTEGER NOT NULL,
                    PRIMARY KEY (user_id, lesson_id)
                )"""
            )
        }
        if (oldVersion < 3) {
            db.execSQL("ALTER TABLE user_progress ADD COLUMN coins INTEGER NOT NULL DEFAULT 0 CHECK (coins >= 0)")
            db.execSQL("""CREATE TABLE IF NOT EXISTS lesson_attempts (
                user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                lesson_id TEXT NOT NULL, attempts INTEGER NOT NULL DEFAULT 0,
                best_stars INTEGER NOT NULL DEFAULT 0 CHECK (best_stars BETWEEN 0 AND 3),
                PRIMARY KEY (user_id, lesson_id))""")
            db.execSQL("""CREATE TABLE IF NOT EXISTS owned_skins (
                user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                skin_id TEXT NOT NULL, PRIMARY KEY (user_id, skin_id))""")
            db.execSQL("INSERT OR IGNORE INTO owned_skins(user_id, skin_id) SELECT id, 'jar' FROM users")
            db.execSQL("INSERT OR IGNORE INTO owned_skins(user_id, skin_id) SELECT id, avatar FROM users WHERE avatar IN ('rabbit','jar','corn','colibri')")
            db.execSQL("INSERT OR IGNORE INTO lesson_attempts(user_id, lesson_id, attempts, best_stars) SELECT user_id, lesson_id, 1, stars FROM lesson_progress")
            db.execSQL("""CREATE TABLE IF NOT EXISTS skipped_sections (
                user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                section_id TEXT NOT NULL, skipped_at INTEGER NOT NULL,
                PRIMARY KEY (user_id, section_id))""")
        }
        if (oldVersion < 4) {
            db.execSQL("""CREATE TABLE IF NOT EXISTS completed_game_sections (
                user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                section_id TEXT NOT NULL, completed_at INTEGER NOT NULL,
                PRIMARY KEY (user_id, section_id))""")
        }
        if (oldVersion < 5) {
            db.execSQL("""CREATE TABLE IF NOT EXISTS completed_stories (
                user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                story_id TEXT NOT NULL, completed_at INTEGER NOT NULL,
                PRIMARY KEY (user_id, story_id))""")
            db.execSQL("""CREATE TABLE IF NOT EXISTS account_links (
                local_user_id INTEGER PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
                firebase_uid TEXT NOT NULL UNIQUE,
                link_state TEXT NOT NULL DEFAULT 'LINKED',
                linked_at INTEGER NOT NULL,
                verified_at INTEGER)""")
            db.execSQL("""CREATE TABLE IF NOT EXISTS pending_sync_events (
                event_id TEXT PRIMARY KEY,
                local_user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                event_type TEXT NOT NULL,
                payload_json TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                attempts INTEGER NOT NULL DEFAULT 0,
                last_error TEXT)""")
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_pending_sync_user_time ON pending_sync_events(local_user_id, created_at)")
            db.execSQL("""CREATE TABLE IF NOT EXISTS sync_metadata (
                local_user_id INTEGER PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
                last_success_at INTEGER,
                last_error TEXT)""")
        }
        if (oldVersion < 6) {
            db.execSQL("ALTER TABLE user_progress ADD COLUMN spoken_words INTEGER NOT NULL DEFAULT 0 CHECK (spoken_words >= 0)")
            // La versión anterior no guardaba el contador; las insignias permiten recuperar un mínimo conocido.
            db.execSQL("""UPDATE user_progress SET spoken_words = CASE
                WHEN EXISTS (SELECT 1 FROM badges WHERE badges.user_id = user_progress.user_id AND badge_id = 'speak_50') THEN 50
                WHEN EXISTS (SELECT 1 FROM badges WHERE badges.user_id = user_progress.user_id AND badge_id = 'speak_10') THEN 10
                ELSE 0 END""")
        }
        if (oldVersion < 7) {
            db.execSQL("ALTER TABLE user_progress ADD COLUMN time_zone_id TEXT NOT NULL DEFAULT 'UTC'")
            db.execSQL("UPDATE user_progress SET time_zone_id = ?", arrayOf(TimeZone.getDefault().id))
        }
    }

    companion object {
        const val VERSION = 7

        @Volatile
        private var instance: YuhmuDatabase? = null

        fun get(context: Context): YuhmuDatabase =
            instance ?: synchronized(this) {
                instance ?: YuhmuDatabase(context).also { instance = it }
            }

        val SCHEMA = listOf(
            """CREATE TABLE users (
                id              INTEGER PRIMARY KEY AUTOINCREMENT,
                username        TEXT    NOT NULL UNIQUE COLLATE NOCASE,
                display_name    TEXT    NOT NULL,
                avatar          TEXT    NOT NULL DEFAULT '🌽',
                password_hash   TEXT    NOT NULL,
                recovery_hash   TEXT    NOT NULL,
                failed_attempts INTEGER NOT NULL DEFAULT 0,
                locked_until    INTEGER NOT NULL DEFAULT 0,
                created_at      INTEGER NOT NULL,
                last_login_at   INTEGER
            )""",
            """CREATE TABLE sessions (
                id         INTEGER PRIMARY KEY AUTOINCREMENT,
                user_id    INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                token_hash TEXT    NOT NULL UNIQUE,
                created_at INTEGER NOT NULL,
                expires_at INTEGER NOT NULL
            )""",
            "CREATE INDEX idx_sessions_user ON sessions(user_id)",
            """CREATE TABLE user_progress (
                user_id            INTEGER PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
                points             INTEGER NOT NULL DEFAULT 0 CHECK (points >= 0),
                coins              INTEGER NOT NULL DEFAULT 0 CHECK (coins >= 0),
                streak             INTEGER NOT NULL DEFAULT 0 CHECK (streak >= 0),
                best_streak        INTEGER NOT NULL DEFAULT 0 CHECK (best_streak >= 0),
                last_active_day    TEXT,
                daily_day          TEXT,
                daily_count        INTEGER NOT NULL DEFAULT 0,
                games_played       INTEGER NOT NULL DEFAULT 0,
                memorama_wins      INTEGER NOT NULL DEFAULT 0,
                perfect_challenges INTEGER NOT NULL DEFAULT 0,
                spoken_words       INTEGER NOT NULL DEFAULT 0 CHECK (spoken_words >= 0),
                time_zone_id       TEXT NOT NULL DEFAULT 'UTC'
            )""",
            """CREATE TABLE lesson_progress (
                user_id      INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                lesson_id    TEXT    NOT NULL,
                stars        INTEGER NOT NULL CHECK (stars BETWEEN 1 AND 3),
                completed_at INTEGER NOT NULL,
                PRIMARY KEY (user_id, lesson_id)
            )""",
            """CREATE TABLE skipped_lessons (
                user_id    INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                lesson_id  TEXT    NOT NULL,
                skipped_at INTEGER NOT NULL,
                PRIMARY KEY (user_id, lesson_id)
            )""",
            """CREATE TABLE skipped_sections (
                user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                section_id TEXT NOT NULL,
                skipped_at INTEGER NOT NULL,
                PRIMARY KEY (user_id, section_id)
            )""",
            """CREATE TABLE lesson_attempts (
                user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                lesson_id TEXT NOT NULL,
                attempts INTEGER NOT NULL DEFAULT 0,
                best_stars INTEGER NOT NULL DEFAULT 0 CHECK (best_stars BETWEEN 0 AND 3),
                PRIMARY KEY (user_id, lesson_id)
            )""",
            """CREATE TABLE owned_skins (
                user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                skin_id TEXT NOT NULL,
                PRIMARY KEY (user_id, skin_id)
            )""",
            """CREATE TABLE completed_game_sections (
                user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                section_id TEXT NOT NULL,
                completed_at INTEGER NOT NULL,
                PRIMARY KEY (user_id, section_id)
            )""",
            """CREATE TABLE completed_stories (
                user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                story_id TEXT NOT NULL,
                completed_at INTEGER NOT NULL,
                PRIMARY KEY (user_id, story_id)
            )""",
            """CREATE TABLE account_links (
                local_user_id INTEGER PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
                firebase_uid TEXT NOT NULL UNIQUE,
                link_state TEXT NOT NULL DEFAULT 'LINKED',
                linked_at INTEGER NOT NULL,
                verified_at INTEGER
            )""",
            """CREATE TABLE pending_sync_events (
                event_id TEXT PRIMARY KEY,
                local_user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                event_type TEXT NOT NULL,
                payload_json TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                attempts INTEGER NOT NULL DEFAULT 0,
                last_error TEXT
            )""",
            "CREATE INDEX idx_pending_sync_user_time ON pending_sync_events(local_user_id, created_at)",
            """CREATE TABLE sync_metadata (
                local_user_id INTEGER PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
                last_success_at INTEGER,
                last_error TEXT
            )""",
            """CREATE TABLE learned_words (
                user_id    INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                word_id    TEXT    NOT NULL,
                learned_at INTEGER NOT NULL,
                PRIMARY KEY (user_id, word_id)
            )""",
            """CREATE TABLE badges (
                user_id   INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                badge_id  TEXT    NOT NULL,
                earned_at INTEGER NOT NULL,
                PRIMARY KEY (user_id, badge_id)
            )""",
            """CREATE TABLE security_events (
                id         INTEGER PRIMARY KEY AUTOINCREMENT,
                user_id    INTEGER REFERENCES users(id) ON DELETE SET NULL,
                event_type TEXT    NOT NULL,
                detail     TEXT,
                created_at INTEGER NOT NULL
            )""",
            "CREATE INDEX idx_events_user_time ON security_events(user_id, created_at DESC)"
        )
    }
}
