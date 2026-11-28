package mx.zentemi.yuhmu.ui.learn

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import mx.zentemi.yuhmu.data.avatarCharacter
import mx.zentemi.yuhmu.model.ChallengeResult
import mx.zentemi.yuhmu.model.Lesson
import mx.zentemi.yuhmu.model.Question
import mx.zentemi.yuhmu.model.QuestionKind
import mx.zentemi.yuhmu.model.Word
import mx.zentemi.yuhmu.ui.components.*
import mx.zentemi.yuhmu.ui.games.MemoramaScreen
import mx.zentemi.yuhmu.ui.theme.Brand
import mx.zentemi.yuhmu.viewmodel.YuhmuViewModel
import kotlin.math.roundToInt

private enum class LessonMiniGame(val title: String) {
    VOCABULARY("Reto de vocabulario"),
    LISTEN_SELECT("Escucha y selecciona"),
    PRONOUNCE("Repite la palabra"),
    FINAL_MEMORY("Memorama final")
}

private data class LessonSession(
    val words: List<Word>,
    val games: List<LessonMiniGame>,
    val questionKindsByWord: Map<String, QuestionKind>
)

private fun createLessonSession(lesson: Lesson, hasAudio: (Word) -> Boolean): LessonSession {
    val base = lesson.words.shuffled()
    var plannedWords = base
    val modes = MutableList(base.size) { LessonMiniGame.VOCABULARY }
    val audioWords = base.filter(hasAudio).shuffled()

    if (base.size >= 2 && audioWords.size >= 2) {
        val chosenAudio = audioWords.take(2)
        val others = base.filterNot { word -> chosenAudio.any { it.id == word.id } }.shuffled()
        plannedWords = others + chosenAudio
        modes[base.size - 2] = LessonMiniGame.LISTEN_SELECT
        modes[base.size - 1] = LessonMiniGame.PRONOUNCE
    } else if (audioWords.isNotEmpty()) {
        val audioIndex = plannedWords.indexOfFirst { it.id == audioWords.first().id }
        if (audioIndex >= 0) modes[audioIndex] = LessonMiniGame.LISTEN_SELECT
    }

    var direction = 0
    val questionKinds = plannedWords.mapIndexed { index, word ->
        val kind = when (modes[index]) {
            LessonMiniGame.LISTEN_SELECT -> QuestionKind.LISTEN
            LessonMiniGame.PRONOUNCE, LessonMiniGame.FINAL_MEMORY -> QuestionKind.YUHMU_TO_SPANISH
            LessonMiniGame.VOCABULARY -> {
                val selected = if (direction % 2 == 0) QuestionKind.YUHMU_TO_SPANISH else QuestionKind.SPANISH_TO_YUHMU
                direction++
                selected
            }
        }
        word.id to kind
    }.toMap()

    val assignments = plannedWords.zip(modes).shuffled()
    val sessionWords = assignments.map { it.first }
    val sessionGames = assignments.map { it.second }.toMutableList()
    if (sessionWords.size == 4 && kotlin.random.Random.nextBoolean()) sessionGames += LessonMiniGame.FINAL_MEMORY
    return LessonSession(sessionWords, sessionGames, questionKinds)
}

@Composable
fun LessonMiniGamesScreen(lesson: Lesson, vm: YuhmuViewModel, onClose: () -> Unit) {
    val progress by vm.progress.collectAsState()
    val pendingAchievementIDs by vm.pendingAchievementIDs.collectAsState()
    var session by remember(lesson.id) { mutableStateOf<LessonSession?>(null) }
    var gameIndex by remember(lesson.id) { mutableIntStateOf(0) }
    var question by remember(lesson.id) { mutableStateOf<Question?>(null) }
    var selected by remember(lesson.id) { mutableStateOf<String?>(null) }
    var checked by remember(lesson.id) { mutableStateOf(false) }
    var memoryCompleted by remember(lesson.id) { mutableStateOf(false) }
    var showWordCards by remember(lesson.id) { mutableStateOf(false) }
    var cardIndex by remember(lesson.id) { mutableIntStateOf(0) }
    var cardFlipped by remember(lesson.id) { mutableStateOf(false) }
    var pronunciationRetry by remember(lesson.id) { mutableIntStateOf(0) }
    var correct by remember(lesson.id) { mutableIntStateOf(0) }
    var mistakes by remember(lesson.id) { mutableIntStateOf(0) }
    var combo by remember(lesson.id) { mutableIntStateOf(0) }
    var bestCombo by remember(lesson.id) { mutableIntStateOf(0) }
    var skippedAudioGames by remember(lesson.id) { mutableIntStateOf(0) }
    var starPenalty by remember(lesson.id) { mutableIntStateOf(0) }
    var finished by remember(lesson.id) { mutableStateOf<ChallengeResult?>(null) }
    var showExitDialog by remember { mutableStateOf(false) }
    var showSkipAudioDialog by remember { mutableStateOf(false) }

    LaunchedEffect(lesson.id) {
        session = createLessonSession(lesson) { vm.audio.hasAudio(it.id) }
    }

    val activeSession = session
    val games = activeSession?.games.orEmpty()
    val words = activeSession?.words.orEmpty()
    val game = games.getOrNull(gameIndex)
    val word = words.getOrNull(gameIndex % words.size.coerceAtLeast(1))
    val answer = question?.answer ?: word?.spanish.orEmpty()
    val wasCorrect = checked && if (game == LessonMiniGame.FINAL_MEMORY) memoryCompleted else selected == answer

    fun makeQuestion(index: Int): Question? {
        val currentSession = session ?: return null
        val currentGame = currentSession.games.getOrNull(index) ?: return null
        val target = currentSession.words.getOrNull(index % currentSession.words.size) ?: return null
        val kind = when (currentGame) {
            LessonMiniGame.LISTEN_SELECT -> if (vm.audio.hasAudio(target.id)) QuestionKind.LISTEN else QuestionKind.YUHMU_TO_SPANISH
            LessonMiniGame.VOCABULARY -> currentSession.questionKindsByWord[target.id] ?: QuestionKind.YUHMU_TO_SPANISH
            LessonMiniGame.PRONOUNCE, LessonMiniGame.FINAL_MEMORY -> QuestionKind.YUHMU_TO_SPANISH
        }
        return vm.content.makeLessonQuestion(target, kind, lesson.words)
    }

    fun finishLesson() {
        val total = (correct + mistakes + skippedAudioGames).coerceAtLeast(1)
        val accuracy = correct.toDouble() / total
        val alreadyAttempted = lesson.id in progress.attemptedLessons
        val xp = if (alreadyAttempted) 0 else ((20 + lesson.words.size * 8) * accuracy).roundToInt()
        val coins = if (alreadyAttempted) 0 else ((10 + lesson.words.size * 5) * accuracy).roundToInt()
        val raw = ChallengeResult(
            correct = correct,
            total = total,
            points = correct * 10,
            livesLeft = 0,
            bestCombo = bestCombo,
            mistakes = mistakes,
            previousBestStars = progress.completedLessons[lesson.id] ?: 0,
            xpAward = xp,
            coinsAward = coins
        )
        val result = raw.copy(starsOverride = (raw.stars - starPenalty).coerceAtLeast(0))
        vm.completeLesson(lesson, result)
        finished = result
    }

    fun prepareCurrentQuestion() {
        question = makeQuestion(gameIndex)
        selected = null
        checked = false
        memoryCompleted = false
        pronunciationRetry = 0
    }

    fun advanceToNextGame() {
        gameIndex++
        prepareCurrentQuestion()
    }

    fun advanceAfterCurrentGame() {
        if (gameIndex + 1 >= games.size) {
            finishLesson()
        } else {
            advanceToNextGame()
        }
    }

    fun markPassed() {
        if (checked) return
        correct++
        combo++
        bestCombo = maxOf(bestCombo, combo)
        selected = answer
        checked = true
    }

    LaunchedEffect(gameIndex, game, session) {
        prepareCurrentQuestion()
    }

    LaunchedEffect(gameIndex, game) {
        if (game == LessonMiniGame.LISTEN_SELECT) word?.let { vm.audio.play(it.id) }
    }

    LaunchedEffect(gameIndex, checked, wasCorrect) {
        if (checked && wasCorrect && finished == null) {
            snapshotFlow { showWordCards }.first { isOpen -> !isOpen }
            delay(600)
            if (gameIndex + 1 >= games.size) finishLesson() else advanceAfterCurrentGame()
        }
    }

    val done = finished
    if (done != null) {
        Box(Modifier.fillMaxSize().background(Brand.bg)) {
            ResultContent(done, onClose, pendingAchievementIDs, vm::clearPendingAchievements)
        }
        return
    }
    if (activeSession == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator(color = Brand.purple) }
        return
    }
    if (game == null || word == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No hay actividades disponibles en este nivel.") }
        return
    }

    Column(
        Modifier.fillMaxSize().background(Brand.bg).systemBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = { showExitDialog = true }) {
                Icon(Icons.Filled.Close, contentDescription = "Salir de la lección", tint = Brand.gray)
            }
            ChunkyProgress((gameIndex + if (checked && wasCorrect) 1f else 0f) / games.size.coerceAtLeast(1), Modifier.weight(1f))
            Text("${gameIndex + 1}/${games.size}", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Brand.gray)
            IconButton(onClick = { showWordCards = true }) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "Ver tarjetas de vocabulario", tint = Brand.purple)
            }
        }
        Text(game.title, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = Brand.purple, textAlign = TextAlign.Center)

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            when (game) {
                LessonMiniGame.VOCABULARY, LessonMiniGame.LISTEN_SELECT -> {
                    val currentQuestion = question
                    if (currentQuestion != null) {
                        Column(
                            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (game == LessonMiniGame.LISTEN_SELECT) {
                                Text("Escucha la palabra", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Brand.ink)
                                ChunkyCircle(66.dp, Brand.purpleMid, Brand.purpleMidDark, onClick = { vm.audio.play(currentQuestion.wordId) }) {
                                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Reproducir audio", tint = Color.White)
                                }
                                ContextHintCard(currentQuestion.context, word.note)
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(currentQuestion.prompt, fontSize = 29.sp, fontWeight = FontWeight.ExtraBold,
                                        color = Brand.purple, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (currentQuestion.kind == QuestionKind.YUHMU_TO_SPANISH && vm.audio.hasAudio(word.id)) {
                                        IconButton(onClick = { vm.audio.play(word.id) }) {
                                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Escuchar la palabra", tint = Brand.purpleMid)
                                        }
                                    }
                                }
                                ContextHintCard(currentQuestion.context, word.note)
                            }
                            currentQuestion.options.forEach { option ->
                                val state = when {
                                    !checked && selected == option -> OptionState.SELECTED
                                    !checked -> OptionState.IDLE
                                    option == answer -> OptionState.CORRECT
                                    option == selected -> OptionState.WRONG
                                    else -> OptionState.DIM
                                }
                                OptionCard(option, state, enabled = !checked) { selected = option }
                            }
                        }
                    }
                }
                LessonMiniGame.PRONOUNCE -> Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LearningIllustration(word, size = 86.dp)
                    Text(word.yuhmu, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = if (checked && wasCorrect) Brand.greenDark else Brand.purple,
                        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(word.spanish, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Brand.ink, textAlign = TextAlign.Center)
                    if (vm.audio.hasAudio(word.id)) {
                        ChunkyCircle(48.dp, Brand.gold, Brand.goldDark, onClick = { vm.audio.play(word.id) }) {
                            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Reproducir pronunciación", tint = Color.White)
                        }
                    }
                    key(gameIndex, pronunciationRetry) {
                        PronunciationPractice(
                            word = word,
                            vm = vm,
                            onPassed = { markPassed() },
                            isInteractionDisabled = checked,
                            onFailed = { mistakes++; combo = 0; checked = true }
                        )
                    }
                }
                LessonMiniGame.FINAL_MEMORY -> MemoramaScreen(
                    words = lesson.words,
                    vm = vm,
                    onClose = {},
                    modifier = Modifier.fillMaxSize(),
                    practiceOnly = true,
                    onPracticeComplete = {
                        memoryCompleted = true
                        selected = answer
                        checked = true
                    }
                )
            }
        }

        when {
            checked && wasCorrect -> Text("¡Correcto!", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Brand.greenDark)
            checked -> {
                Text("Inténtalo otra vez", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = Brand.orange)
                ChunkyButton("Intentar de nuevo", color = Brand.orange, edge = Color(0xFFD97A00), onClick = {
                    selected = null
                    checked = false
                    if (game == LessonMiniGame.PRONOUNCE) pronunciationRetry++
                })
            }
            game == LessonMiniGame.VOCABULARY || game == LessonMiniGame.LISTEN_SELECT -> ChunkyButton(
                "Comprobar", enabled = selected != null, onClick = {
                    val chosen = selected ?: return@ChunkyButton
                    checked = true
                    if (chosen == answer) {
                        correct++
                        combo++
                        bestCombo = maxOf(bestCombo, combo)
                    } else {
                        mistakes++
                        combo = 0
                    }
                }
            )
        }
        if (!checked && (game == LessonMiniGame.LISTEN_SELECT || game == LessonMiniGame.PRONOUNCE)) {
            TextButton(onClick = { showSkipAudioDialog = true }) {
                Text("No puedo hablar o escuchar ahora", color = Brand.purpleMid, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showWordCards) LessonFlashcardSheet(
        lesson = lesson,
        vm = vm,
        page = cardIndex,
        onPageChange = { cardIndex = it },
        flipped = cardFlipped,
        onFlip = { cardFlipped = !cardFlipped },
        onFlipReset = { cardFlipped = false },
        onDismiss = { showWordCards = false }
    )

    if (showExitDialog) AlertDialog(
        onDismissRequest = { showExitDialog = false },
        title = { Text("¿Salir de la lección?", fontWeight = FontWeight.ExtraBold) },
        text = { Text("Perderás el progreso de esta sesión. ¿Quieres salir?") },
        confirmButton = { TextButton(onClick = onClose) { Text("Salir", color = Brand.red, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = { showExitDialog = false }) { Text("Seguir aprendiendo", color = Brand.purple) } }
    )
    if (showSkipAudioDialog) AlertDialog(
        onDismissRequest = { showSkipAudioDialog = false },
        title = { Text("¿Saltar este minijuego?", fontWeight = FontWeight.ExtraBold) },
        text = { Text("Si lo saltas, perderás una estrella al terminar el nivel.") },
        confirmButton = { TextButton(onClick = {
            showSkipAudioDialog = false
            starPenalty++
            skippedAudioGames++
            combo = 0
            advanceAfterCurrentGame()
        }) { Text("Saltar y perder 1 estrella", color = Brand.red, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = { showSkipAudioDialog = false }) { Text("Seguir jugando", color = Brand.purple) } }
    )
}

@Composable
private fun ContextHintCard(context: String?, note: String?) {
    val hasContext = !context.isNullOrBlank()
    val hasNote = !note.isNullOrBlank()
    if (!hasContext && !hasNote) return
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(Brand.lavender.copy(alpha = 0.45f)).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text("PISTA EN CONTEXTO", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = Brand.purpleMid, letterSpacing = 0.7.sp)
        if (hasContext) Text(context.orEmpty(), fontSize = 14.sp, lineHeight = 19.sp, color = Brand.ink, textAlign = TextAlign.Center)
        if (hasNote) Text("Dato útil: ${note.orEmpty()}", fontSize = 12.sp, lineHeight = 17.sp, color = Brand.purple, textAlign = TextAlign.Center)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LessonFlashcardSheet(
    lesson: Lesson,
    vm: YuhmuViewModel,
    page: Int,
    onPageChange: (Int) -> Unit,
    flipped: Boolean,
    onFlip: () -> Unit,
    onFlipReset: () -> Unit,
    onDismiss: () -> Unit
) {
    val pager = rememberPagerState(initialPage = page, pageCount = { lesson.words.size })
    LaunchedEffect(pager.currentPage) {
        onPageChange(pager.currentPage)
        onFlipReset()
    }
    LaunchedEffect(page) {
        if (pager.currentPage != page) pager.scrollToPage(page)
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.88f).padding(horizontal = 18.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Tarjetas del nivel", Modifier.weight(1f), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = Brand.purple)
                Mascot(size = 34.dp, mood = Mood.HAPPY, character = vm.progress.collectAsState().value.avatarCharacter())
                Spacer(Modifier.width(8.dp))
                Text("${page + 1}/${lesson.words.size}", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Brand.gray)
            }
            Spacer(Modifier.height(10.dp))
            ChunkyProgress((page + 1).toFloat() / lesson.words.size.coerceAtLeast(1), color = Brand.purpleMid)
            HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { index ->
                val word = lesson.words[index]
                Column(Modifier.fillMaxSize().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(min = 270.dp).clip(RoundedCornerShape(26.dp)).background(Color.White)
                            .clickable { onFlip() }.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        LearningIllustration(word, size = 82.dp)
                        if (flipped) {
                            Text("En español", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Brand.gray)
                            Text(word.spanish, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = Brand.ink, textAlign = TextAlign.Center)
                            word.note?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 13.sp, color = Brand.gray, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                            word.context?.takeIf { it.isNotBlank() }?.let { Text(it, fontSize = 13.sp, color = Brand.purple, maxLines = 3, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) }
                            Text("Toca para volver", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Brand.gray)
                        } else {
                            Text(word.yuhmu, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = Brand.purple, textAlign = TextAlign.Center)
                            Text("Toca para descubrir", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Brand.purpleMid)
                        }
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                lesson.words.indices.forEach { index ->
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (index == page) Brand.purpleMid else Brand.grayLight))
                }
            }
            Text("Desliza para cambiar de palabra", Modifier.padding(top = 8.dp, bottom = 10.dp), fontSize = 12.sp, color = Brand.gray)
        }
    }
}
