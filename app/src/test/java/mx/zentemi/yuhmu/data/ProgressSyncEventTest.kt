package mx.zentemi.yuhmu.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ProgressSyncEventTest {
    @Test fun deltaContainsOnlyNewProgressAndBestStars() {
        val before = UserProgress(points = 20, completedLessons = mapOf("l1" to 1), learnedWordIds = setOf("w1"), lessonAttemptCounts = mapOf("l1" to 1))
        val after = before.copy(points = 35, completedLessons = mapOf("l1" to 3, "l2" to 2), learnedWordIds = setOf("w1", "w2"), lessonAttemptCounts = mapOf("l1" to 2, "l2" to 3))
        val delta = progressDelta(before, after)
        assertEquals(15, delta.points)
        assertEquals(mapOf("l1" to 3, "l2" to 2), delta.completedLessons)
        assertEquals(mapOf("l1" to 2, "l2" to 3), delta.lessonAttemptCounts)
        assertEquals(setOf("w2"), delta.learnedWordIds)
    }

    @Test fun restoredProgressUnionsLearningAndKeepsBestCounters() {
        val local = UserProgress(points = 100, coins = 10, completedLessons = mapOf("l1" to 1), learnedWordIds = setOf("w1"), skippedLessons = setOf("l2"), lessonAttemptCounts = mapOf("l1" to 2))
        val remote = UserProgress(points = 80, coins = 20, completedLessons = mapOf("l1" to 3, "l2" to 2), learnedWordIds = setOf("w2"), storiesDone = setOf("s1"), lessonAttemptCounts = mapOf("l1" to 4, "l2" to 1))
        val merged = mergeRestoredProgress(local, remote)
        assertEquals(100, merged.points)
        assertEquals(20, merged.coins)
        assertEquals(mapOf("l1" to 3, "l2" to 2), merged.completedLessons)
        assertEquals(mapOf("l1" to 4, "l2" to 1), merged.lessonAttemptCounts)
        assertEquals(setOf("w1", "w2"), merged.learnedWordIds)
        assertEquals(setOf("s1"), merged.storiesDone)
        assertTrue(merged.skippedLessons.isEmpty())
    }

    @Test fun freshDeviceRestoresRemoteSelectedCharacter() {
        val remote = UserProgress(points = 10, ownedSkins = setOf("jar", "rabbit"), selectedAvatar = "rabbit", timeZoneId = "America/Tijuana")
        val restored = mergeRestoredProgress(UserProgress(), remote)
        assertEquals("rabbit", restored.selectedAvatar)
        assertEquals("America/Tijuana", restored.timeZoneId)
    }

    @Test fun restoreUsesTheMostRecentActivityAndKeepsLifetimeDailyCount() {
        val local = UserProgress(lastActiveDay = "2025-01-02", streak = 2, dailyDay = "2025-01-02", dailyCount = 1)
        val remote = UserProgress(lastActiveDay = "2025-01-01", streak = 8, dailyDay = "2025-01-01", dailyCount = 6)
        val merged = mergeRestoredProgress(local, remote)
        assertEquals("2025-01-02", merged.lastActiveDay)
        assertEquals(2, merged.streak)
        assertEquals("2025-01-02", merged.dailyDay)
        assertEquals(6, merged.dailyCount)
    }

    @Test fun localCalendarDayUsesTheProfileTimeZone() {
        val instant = Instant.parse("2025-01-02T06:30:00Z").toEpochMilli()
        assertEquals("2025-01-01", dayStringAt(instant, "America/Tijuana"))
        assertEquals("2025-01-02", dayStringAt(instant, "America/Mexico_City"))
        assertEquals(dayNumberAt(instant, "UTC") - 1, dayNumberAt(instant, "America/Tijuana"))
        assertEquals(dayNumberAt(instant, "UTC"), dayNumberAt(instant, "America/Mexico_City"))
    }

    @Test fun activityDeltaCarriesTheAbsoluteCurrentAndBestStreak() {
        val before = UserProgress(lastActiveDay = "2025-01-01", streak = 3, bestStreak = 5)
        val after = before.copy(lastActiveDay = "2025-01-02", streak = 4)
        val delta = progressDelta(before, after)
        assertEquals("2025-01-02", delta.lastActiveDay)
        assertEquals(4, delta.streak)
        assertEquals(5, delta.bestStreak)
    }

    @Test fun cloudDeltaUnionsProgressAndAppliesDailyCompletionOnce() {
        val old = UserProgress(points = 20, coins = 8, learnedWordIds = setOf("w1"), dailyCount = 2,
            dailyDay = "2025-01-01", completedLessons = mapOf("l1" to 1))
        val delta = ProgressDelta(points = 10, coins = -3, dailyDay = "2025-01-02", dailyCount = 1,
            learnedWordIds = setOf("w2"), completedLessons = mapOf("l1" to 3), skippedLessonsAdded = setOf("l1", "l2"))
        val counted = applyCloudDelta(old, delta, countDailyCompletion = true)
        val duplicateDay = applyCloudDelta(counted, delta, countDailyCompletion = false)
        assertEquals(30, duplicateDay.points)
        assertEquals(5, duplicateDay.coins)
        assertEquals(3, duplicateDay.dailyCount)
        assertEquals(setOf("w1", "w2"), duplicateDay.learnedWordIds)
        assertEquals(mapOf("l1" to 3), duplicateDay.completedLessons)
        assertEquals(setOf("l2"), duplicateDay.skippedLessons)
    }
}
