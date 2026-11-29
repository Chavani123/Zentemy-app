package mx.zentemi.yuhmu.data

import kotlinx.serialization.Serializable
import kotlin.math.max

/** Cambios de progreso de una sola operación local; se aplica una vez en el servidor por eventId. */
@Serializable
data class ProgressSyncEvent(
    val eventId: String,
    val eventType: String = "progress_delta",
    val createdAt: Long,
    val delta: ProgressDelta = ProgressDelta(),
    val snapshot: UserProgress? = null
)

@Serializable
data class ProgressDelta(
    val name: String? = null,
    val selectedAvatar: String? = null,
    val points: Int = 0,
    val coins: Int = 0,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val lastActiveDay: String? = null,
    val timeZoneId: String? = null,
    val dailyDay: String? = null,
    val dailyCount: Int = 0,
    val gamesPlayed: Int = 0,
    val memoramaWins: Int = 0,
    val perfectChallenges: Int = 0,
    val spokenWords: Int = 0,
    val completedLessons: Map<String, Int> = emptyMap(),
    val attemptedLessons: Set<String> = emptySet(),
    val lessonAttemptCounts: Map<String, Int> = emptyMap(),
    val skippedLessonsAdded: Set<String> = emptySet(),
    val skippedLessonsRemoved: Set<String> = emptySet(),
    val skippedSectionsAdded: Set<String> = emptySet(),
    val skippedSectionsRemoved: Set<String> = emptySet(),
    val learnedWordIds: Set<String> = emptySet(),
    val storiesDone: Set<String> = emptySet(),
    val badges: Set<String> = emptySet(),
    val ownedSkins: Set<String> = emptySet(),
    val completedGameSections: Set<String> = emptySet()
)

fun progressDelta(before: UserProgress, after: UserProgress): ProgressDelta = ProgressDelta(
    name = after.name.takeIf { it != before.name },
    selectedAvatar = after.selectedAvatar.takeIf { it != before.selectedAvatar },
    points = after.points - before.points,
    coins = after.coins - before.coins,
    streak = after.streak.takeIf { after.lastActiveDay != before.lastActiveDay } ?: 0,
    bestStreak = after.bestStreak,
    lastActiveDay = after.lastActiveDay.takeIf { it != before.lastActiveDay },
    timeZoneId = after.timeZoneId.takeIf { it != before.timeZoneId },
    dailyDay = after.dailyDay.takeIf { it != before.dailyDay },
    dailyCount = after.dailyCount - before.dailyCount,
    gamesPlayed = after.gamesPlayed - before.gamesPlayed,
    memoramaWins = after.memoramaWins - before.memoramaWins,
    perfectChallenges = after.perfectChallenges - before.perfectChallenges,
    spokenWords = after.spokenWords - before.spokenWords,
    completedLessons = after.completedLessons.filter { (id, stars) -> stars > (before.completedLessons[id] ?: 0) },
    attemptedLessons = after.attemptedLessons - before.attemptedLessons,
    lessonAttemptCounts = after.lessonAttemptCounts.filter { (id, count) -> count > (before.lessonAttemptCounts[id] ?: 0) },
    skippedLessonsAdded = after.skippedLessons - before.skippedLessons,
    skippedLessonsRemoved = before.skippedLessons - after.skippedLessons,
    skippedSectionsAdded = after.skippedSections - before.skippedSections,
    skippedSectionsRemoved = before.skippedSections - after.skippedSections,
    learnedWordIds = after.learnedWordIds - before.learnedWordIds,
    storiesDone = after.storiesDone - before.storiesDone,
    badges = after.badges - before.badges,
    ownedSkins = after.ownedSkins - before.ownedSkins,
    completedGameSections = after.completedGameSections - before.completedGameSections
)

/** Aplica de forma idempotente las reglas de combinación a un evento aceptado por Firestore. */
fun applyCloudDelta(old: UserProgress, delta: ProgressDelta, countDailyCompletion: Boolean): UserProgress {
    val latestActivity = (delta.lastActiveDay ?: "") > (old.lastActiveDay ?: "")
    val duplicateDailyReward = delta.dailyCount > 0 && !countDailyCompletion
    val completed = old.completedLessons.toMutableMap()
    delta.completedLessons.forEach { (id, stars) -> completed[id] = max(completed[id] ?: 0, stars) }
    val attempts = old.lessonAttemptCounts.toMutableMap()
    delta.lessonAttemptCounts.forEach { (id, count) -> attempts[id] = max(attempts[id] ?: 0, count) }
    val skippedLessons = (old.skippedLessons + delta.skippedLessonsAdded) - delta.skippedLessonsRemoved - completed.keys
    val skippedSections = (old.skippedSections + delta.skippedSectionsAdded) - delta.skippedSectionsRemoved
    val dailyDay = listOfNotNull(old.dailyDay, delta.dailyDay).maxOrNull()
    return old.copy(
        points = (old.points + if (duplicateDailyReward) 0 else delta.points).coerceAtLeast(0),
        coins = (old.coins + if (duplicateDailyReward) 0 else delta.coins).coerceAtLeast(0),
        streak = if (latestActivity) delta.streak else old.streak,
        bestStreak = max(old.bestStreak, delta.bestStreak),
        lastActiveDay = if (latestActivity) delta.lastActiveDay else old.lastActiveDay,
        timeZoneId = delta.timeZoneId ?: old.timeZoneId,
        completedLessons = completed,
        skippedLessons = skippedLessons,
        skippedSections = skippedSections,
        learnedWordIds = old.learnedWordIds + delta.learnedWordIds,
        badges = old.badges + delta.badges,
        dailyDay = dailyDay,
        dailyCount = old.dailyCount + if (countDailyCompletion && delta.dailyCount > 0) 1 else 0,
        gamesPlayed = (old.gamesPlayed + delta.gamesPlayed).coerceAtLeast(0),
        memoramaWins = (old.memoramaWins + delta.memoramaWins).coerceAtLeast(0),
        perfectChallenges = (old.perfectChallenges + if (duplicateDailyReward) 0 else delta.perfectChallenges).coerceAtLeast(0),
        storiesDone = old.storiesDone + delta.storiesDone,
        spokenWords = (old.spokenWords + delta.spokenWords).coerceAtLeast(0),
        name = delta.name ?: old.name,
        selectedAvatar = delta.selectedAvatar ?: old.selectedAvatar,
        ownedSkins = old.ownedSkins + delta.ownedSkins,
        attemptedLessons = old.attemptedLessons + delta.attemptedLessons + attempts.keys,
        lessonAttemptCounts = attempts,
        completedGameSections = old.completedGameSections + delta.completedGameSections
    )
}

/** Une el progreso recuperado con el dispositivo actual sin reducir avances ya guardados. */
fun mergeRestoredProgress(local: UserProgress, remote: UserProgress): UserProgress {
    val localHasProgress = local.points != 0 || local.coins != 0 || local.streak != 0 || local.bestStreak != 0 ||
        local.lastActiveDay != null || local.dailyDay != null || local.dailyCount != 0 || local.completedLessons.isNotEmpty() || local.skippedLessons.isNotEmpty() ||
        local.skippedSections.isNotEmpty() || local.learnedWordIds.isNotEmpty() || local.badges.isNotEmpty() ||
        local.gamesPlayed != 0 || local.memoramaWins != 0 || local.perfectChallenges != 0 || local.storiesDone.isNotEmpty() ||
        local.spokenWords != 0 || local.selectedAvatar != "jar" || local.ownedSkins != setOf("jar") ||
        local.attemptedLessons.isNotEmpty() || local.lessonAttemptCounts.isNotEmpty() || local.completedGameSections.isNotEmpty()
    val remoteHasProgress = remote.points != 0 || remote.coins != 0 || remote.streak != 0 || remote.bestStreak != 0 ||
        remote.lastActiveDay != null || remote.dailyDay != null || remote.dailyCount != 0 || remote.completedLessons.isNotEmpty() || remote.skippedLessons.isNotEmpty() ||
        remote.skippedSections.isNotEmpty() || remote.learnedWordIds.isNotEmpty() || remote.badges.isNotEmpty() ||
        remote.gamesPlayed != 0 || remote.memoramaWins != 0 || remote.perfectChallenges != 0 || remote.storiesDone.isNotEmpty() ||
        remote.spokenWords != 0 || remote.selectedAvatar != "jar" || remote.ownedSkins != setOf("jar") ||
        remote.attemptedLessons.isNotEmpty() || remote.lessonAttemptCounts.isNotEmpty() || remote.completedGameSections.isNotEmpty()
    val completed = (local.completedLessons.keys + remote.completedLessons.keys).associateWith { id ->
        max(local.completedLessons[id] ?: 0, remote.completedLessons[id] ?: 0)
    }
    val latestActivity = listOfNotNull(local.lastActiveDay, remote.lastActiveDay).maxOrNull()
    val latest = if ((remote.lastActiveDay ?: "") > (local.lastActiveDay ?: "")) remote else local
    val latestDaily = if ((remote.dailyDay ?: "") > (local.dailyDay ?: "")) remote else local
    return local.copy(
        points = max(local.points, remote.points), coins = max(local.coins, remote.coins),
        streak = latest.streak, bestStreak = max(local.bestStreak, remote.bestStreak),
        lastActiveDay = latestActivity,
        timeZoneId = if (remoteHasProgress || !localHasProgress) remote.timeZoneId else local.timeZoneId,
        completedLessons = completed,
        skippedLessons = (local.skippedLessons + remote.skippedLessons) - completed.keys,
        skippedSections = local.skippedSections + remote.skippedSections,
        learnedWordIds = local.learnedWordIds + remote.learnedWordIds,
        badges = local.badges + remote.badges,
        dailyDay = latestDaily.dailyDay,
        dailyCount = max(local.dailyCount, remote.dailyCount),
        gamesPlayed = max(local.gamesPlayed, remote.gamesPlayed),
        memoramaWins = max(local.memoramaWins, remote.memoramaWins),
        perfectChallenges = max(local.perfectChallenges, remote.perfectChallenges),
        storiesDone = local.storiesDone + remote.storiesDone,
        spokenWords = max(local.spokenWords, remote.spokenWords),
        selectedAvatar = if (localHasProgress) local.selectedAvatar else remote.selectedAvatar,
        ownedSkins = local.ownedSkins + remote.ownedSkins,
        attemptedLessons = local.attemptedLessons + remote.attemptedLessons,
        lessonAttemptCounts = (local.lessonAttemptCounts.keys + remote.lessonAttemptCounts.keys).associateWith { id ->
            max(local.lessonAttemptCounts[id] ?: 0, remote.lessonAttemptCounts[id] ?: 0)
        },
        completedGameSections = local.completedGameSections + remote.completedGameSections
    )
}
