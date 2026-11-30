package mx.zentemi.yuhmu.data

import kotlinx.serialization.Serializable
import mx.zentemi.yuhmu.model.AppCharacter
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.Date

@Serializable
data class UserProgress(
    val name: String = "Explorador",
    val points: Int = 0,
    val coins: Int = 0,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val lastActiveDay: String? = null,
    val timeZoneId: String = TimeZone.getDefault().id,
    val completedLessons: Map<String, Int> = emptyMap(),   // lessonId -> estrellas (1..3)
    val skippedLessons: Set<String> = emptySet(),
    val skippedSections: Set<String> = emptySet(),
    val learnedWordIds: Set<String> = emptySet(),
    val badges: Set<String> = emptySet(),
    val dailyDay: String? = null,
    val dailyCount: Int = 0,
    val gamesPlayed: Int = 0,
    val memoramaWins: Int = 0,
    val perfectChallenges: Int = 0,
    val storiesDone: Set<String> = emptySet(),
    val spokenWords: Int = 0,
    val selectedAvatar: String = "jar",
    val ownedSkins: Set<String> = setOf("jar"),
    val attemptedLessons: Set<String> = emptySet(),
    val lessonAttemptCounts: Map<String, Int> = emptyMap(),
    val completedGameSections: Set<String> = emptySet()
)

fun UserProgress.canUseCharacter(character: AppCharacter): Boolean =
    character == AppCharacter.JAR || character.id in ownedSkins

fun UserProgress.avatarCharacter(): AppCharacter =
    AppCharacter.fromId(selectedAvatar).takeIf { canUseCharacter(it) } ?: AppCharacter.JAR

const val LEVEL_STEP = 150
const val MAX_LEVEL = 11
val LEVEL_TITLES = listOf("Semilla", "Brote", "Retoño", "Milpa", "Maíz tierno", "Jilote", "Mazorca", "Cosecha", "Sabio de Ixtenco", "Voz del Yhụmụ", "Guardián Zentemi")

fun dayString(offsetDays: Int = 0, timeZoneId: String = TimeZone.getDefault().id): String {
    val zone = TimeZone.getTimeZone(timeZoneId)
    val cal = Calendar.getInstance(zone)
    cal.add(Calendar.DAY_OF_YEAR, offsetDays)
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = zone }.format(cal.time)
}

internal fun dayStringAt(epochMillis: Long, timeZoneId: String): String {
    val zone = TimeZone.getTimeZone(timeZoneId)
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = zone }.format(Date(epochMillis))
}

/** Número de día desde 1970 en la zona horaria guardada en el perfil. */
fun dayNumber(timeZoneId: String = TimeZone.getDefault().id): Int =
    dayNumberAt(System.currentTimeMillis(), timeZoneId)

internal fun dayNumberAt(epochMillis: Long, timeZoneId: String): Int {
    val localEpochMillis = epochMillis + TimeZone.getTimeZone(timeZoneId).getOffset(epochMillis)
    return (localEpochMillis / 86_400_000L).toInt()
}

// Derivados (equivalentes a las propiedades computadas de ProgressStore)
fun UserProgress.level(): Int = minOf(points / LEVEL_STEP + 1, MAX_LEVEL)
fun UserProgress.levelTitle(): String = LEVEL_TITLES[minOf(level() - 1, LEVEL_TITLES.lastIndex)]
fun UserProgress.levelProgress(): Float = if (level() == MAX_LEVEL) 1f else (points % LEVEL_STEP).toFloat() / LEVEL_STEP
fun UserProgress.pointsToNextLevel(): Int = if (level() == MAX_LEVEL) 0 else LEVEL_STEP - points % LEVEL_STEP
fun UserProgress.dailyDone(): Boolean = dailyDay == dayString(timeZoneId = timeZoneId)

/** Racha vigente: se pierde si pasó más de un día sin actividad. */
fun UserProgress.currentStreak(): Int {
    val last = lastActiveDay ?: return 0
    return if (last == dayString(timeZoneId = timeZoneId) || last == dayString(-1, timeZoneId)) streak else 0
}

private fun UserProgress.withActivity(): UserProgress {
    val today = dayString(timeZoneId = timeZoneId)
    if (lastActiveDay == today) return this
    val newStreak = if (lastActiveDay == dayString(-1, timeZoneId)) streak + 1 else 1
    return copy(streak = newStreak, bestStreak = maxOf(bestStreak, newStreak), lastActiveDay = today)
}

private fun UserProgress.awarded(pts: Int): UserProgress {
    val base = withActivity()
    return base.copy(points = base.points + pts)
}


/** Saltar una unidad solo desbloquea la siguiente; no otorga XP, estrellas ni palabras aprendidas. */
fun UserProgress.afterSkippingLesson(lessonId: String): UserProgress =
    if (lessonId in completedLessons || lessonId in skippedLessons) this
    else copy(skippedLessons = skippedLessons + lessonId)

/** Reglas de insignias (idénticas a evaluateBadges() en iOS). */
fun UserProgress.withBadges(totalLessons: Int? = null): UserProgress {
    val b = badges.toMutableSet()
    val lessons = completedLessons.size
    val words = learnedWordIds.size
    if (lessons >= 1) b += "first_lesson"
    if (lessons >= 5) b += "lessons_5"
    if (bestStreak >= 3) b += "streak_3"
    if (bestStreak >= 7) b += "streak_7"
    if (words >= 50) b += "words_50"
    if (words >= 100) b += "words_100"
    if (points >= 500) b += "points_500"
    if (dailyCount >= 1) b += "daily_1"
    if (memoramaWins >= 1) b += "memorama_1"
    if (perfectChallenges >= 1) b += "perfect_1"
    if (lessons >= 20) b += "lessons_20"
    if (words >= 150) b += "words_150"
    if (points >= 1500) b += "points_1500"
    if (storiesDone.isNotEmpty()) b += "story_1"
    if (storiesDone.size >= 4) b += "story_4"
    if (spokenWords >= 10) b += "speak_10"
    if (spokenWords >= 50) b += "speak_50"
    if (totalLessons != null && totalLessons > 0 && level() >= 11 && attemptedLessons.size >= totalLessons &&
        completedLessons.size >= totalLessons && completedLessons.values.all { it == 3 }) b += "earned_everything"
    return copy(badges = b)
}

// Acciones puras: devuelven el nuevo progreso
fun UserProgress.afterLesson(lessonId: String, categoryId: String, wordIds: List<String>, result: mx.zentemi.yuhmu.model.ChallengeResult): UserProgress {
    val firstCompletion = lessonId !in attemptedLessons
    var n = copy(
        attemptedLessons = attemptedLessons + lessonId,
        lessonAttemptCounts = lessonAttemptCounts + (lessonId to ((lessonAttemptCounts[lessonId] ?: 0) + 1)),
        skippedLessons = skippedLessons - lessonId,
        skippedSections = skippedSections - categoryId
    )
    if (firstCompletion) n = n.awarded(result.earnedXP).copy(coins = n.coins + result.coinsAward)
    if (result.stars > 0) n = n.copy(
        completedLessons = n.completedLessons + (lessonId to maxOf(n.completedLessons[lessonId] ?: 0, result.stars)),
        learnedWordIds = n.learnedWordIds + wordIds
    )
    if (result.total > 0 && result.correct == result.total && result.mistakes == 0) n = n.copy(perfectChallenges = n.perfectChallenges + 1)
    return n
}

fun UserProgress.afterDaily(points: Int): UserProgress {
    if (dailyDone()) return this
    val n = awarded(points + 50)
    return n.copy(dailyDay = dayString(timeZoneId = timeZoneId), dailyCount = n.dailyCount + 1)
}

fun UserProgress.afterDaily(result: mx.zentemi.yuhmu.model.ChallengeResult): UserProgress {
    if (dailyDone()) return this
    val n = awarded(result.earnedXP).copy(coins = coins + result.coinsAward)
    return n.copy(dailyDay = dayString(timeZoneId = timeZoneId), dailyCount = dailyCount + 1,
        perfectChallenges = perfectChallenges + if (result.total > 0 && result.correct == result.total && result.mistakes == 0) 1 else 0)
}

fun UserProgress.afterChallenge(points: Int, correct: Int, total: Int): UserProgress {
    var n = awarded(points).copy(gamesPlayed = gamesPlayed + 1)
    if (total > 0 && correct == total) n = n.copy(perfectChallenges = n.perfectChallenges + 1)
    return n
}

fun UserProgress.afterChallenge(result: mx.zentemi.yuhmu.model.ChallengeResult): UserProgress {
    val n = awarded(result.earnedXP).copy(coins = coins + result.coinsAward, gamesPlayed = gamesPlayed + 1)
    return n.copy(perfectChallenges = perfectChallenges + if (result.total > 0 && result.correct == result.total && result.mistakes == 0) 1 else 0)
}

fun UserProgress.afterMemorama(points: Int, won: Boolean): UserProgress {
    val n = awarded(points).copy(gamesPlayed = gamesPlayed + 1)
    return if (won) n.copy(memoramaWins = n.memoramaWins + 1) else n
}

/** Primera finalización de cada actividad de Juegos; las repeticiones no vuelven a pagar. */
fun UserProgress.afterGameSection(sectionId: String, result: mx.zentemi.yuhmu.model.ChallengeResult): UserProgress {
    if (sectionId in completedGameSections) return this
    val n = awarded(result.earnedXP).copy(
        coins = coins + result.coinsAward,
        gamesPlayed = gamesPlayed + 1,
        completedGameSections = completedGameSections + sectionId
    )
    return n.copy(
        memoramaWins = memoramaWins + if (sectionId.startsWith("memorama:")) 1 else 0,
        perfectChallenges = n.perfectChallenges +
            if (result.total > 0 && result.correct == result.total && result.mistakes == 0) 1 else 0
    )
}

fun UserProgress.afterStory(storyId: String, points: Int): UserProgress {
    val n = awarded(if (storyId in storiesDone) points / 3 else points)
    return n.copy(storiesDone = n.storiesDone + storyId)
}

fun UserProgress.afterSpoken(points: Int): UserProgress {
    val n = awarded(points)
    return n.copy(spokenWords = n.spokenWords + 1)
}
