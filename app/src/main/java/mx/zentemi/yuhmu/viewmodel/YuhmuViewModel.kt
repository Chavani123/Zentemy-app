package mx.zentemi.yuhmu.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import mx.zentemi.yuhmu.audio.AudioPlayer
import mx.zentemi.yuhmu.audio.VoiceMatcher
import mx.zentemi.yuhmu.data.*
import mx.zentemi.yuhmu.model.ChallengeResult
import mx.zentemi.yuhmu.model.Lesson
import mx.zentemi.yuhmu.model.User

import mx.zentemi.yuhmu.util.AppLanguage
import mx.zentemi.yuhmu.util.LanguageManager

/** Contenido + progreso del usuario con sesión activa (se enlaza con bindUser al iniciar sesión). */
class YuhmuViewModel(app: Application) : AndroidViewModel(app) {

    val audio = AudioPlayer(app)
    val content = ContentRepository(app, audio)
    val voice = VoiceMatcher(app, audio)
    private val repo = ProgressRepository(app)
    private val writeLock = Mutex()

    private var userId: Long? = null

    private val _progress = MutableStateFlow(UserProgress())
    val progress: StateFlow<UserProgress> = _progress.asStateFlow()

    private val _language = MutableStateFlow(LanguageManager.getLanguage(app))
    val language: StateFlow<AppLanguage> = _language.asStateFlow()
    init { LanguageManager.applyLocale(app, _language.value) }
    private val _pendingAchievementIDs = MutableStateFlow<List<String>>(emptyList())
    val pendingAchievementIDs: StateFlow<List<String>> = _pendingAchievementIDs.asStateFlow()
    fun clearPendingAchievements() { _pendingAchievementIDs.value = emptyList() }

    fun setLanguage(lang: AppLanguage) {
        LanguageManager.setLanguage(getApplication(), lang)
        _language.value = lang
    }

    fun bindUser(user: User) {
        if (userId == user.id) {
            _progress.value = _progress.value.copy(name = user.displayName, selectedAvatar = user.avatar)
            return
        }
        userId = user.id
        _progress.value = UserProgress(name = user.displayName, selectedAvatar = user.avatar)
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { repo.load(user.id) }
            if (userId == user.id) _progress.value = loaded.copy(name = user.displayName, selectedAvatar = user.avatar)
        }
    }

    fun setAvatar(avatarId: String) = update { it.copy(selectedAvatar = avatarId) }

    fun unbind() {
        userId = null
        _progress.value = UserProgress()
    }

    private fun update(totalLessons: Int? = null, revealNewAchievements: Boolean = false, transform: (UserProgress) -> UserProgress) {
        val id = userId ?: return
        val previous = _progress.value
        val next = transform(previous).withBadges(totalLessons)
        if (revealNewAchievements) _pendingAchievementIDs.value = next.badges.filter { it !in previous.badges }
        _progress.value = next
        viewModelScope.launch(Dispatchers.IO) { writeLock.withLock { repo.save(id, next) } }
    }

    fun skipLesson(lesson: Lesson) = update { it.afterSkippingLesson(lesson.id) }

    fun skipSection(lesson: Lesson) = update {
        it.afterSkippingLesson(lesson.id).copy(skippedSections = it.skippedSections + lesson.categoryId)
    }

    fun completeLesson(lesson: Lesson, result: ChallengeResult) = update(totalLessons = content.lessons.size, revealNewAchievements = true) {
        it.afterLesson(lesson.id, lesson.categoryId, lesson.words.map { w -> w.id }, result)
    }

    fun completeDaily(result: ChallengeResult) = update { it.afterDaily(result) }

    fun recordChallenge(result: ChallengeResult) = update {
        it.afterChallenge(result)
    }

    fun completeGameSection(sectionId: String, result: ChallengeResult) = update {
        it.afterGameSection(sectionId, result)
    }

    fun completeStory(storyId: String, points: Int) = update { it.afterStory(storyId, points) }

    fun recordSpoken(points: Int = 5) = update { it.afterSpoken(points) }

    fun recordMemorama(points: Int, won: Boolean) = update { it.afterMemorama(points, won) }

    fun storyXPReward(storyId: String, basePoints: Int): Int = if (storyId in _progress.value.storiesDone) basePoints / 3 else basePoints

    fun purchaseSkin(character: mx.zentemi.yuhmu.model.AppCharacter): Boolean {
        val p = _progress.value
        if (character.id in p.ownedSkins || p.coins < character.price) return false
        update { it.copy(coins = it.coins - character.price, ownedSkins = it.ownedSkins + character.id) }
        return true
    }

    override fun onCleared() {
        audio.release()
        super.onCleared()
    }
}
