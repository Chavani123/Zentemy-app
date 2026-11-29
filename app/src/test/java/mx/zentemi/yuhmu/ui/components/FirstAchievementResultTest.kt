package mx.zentemi.yuhmu.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import mx.zentemi.yuhmu.data.UserProgress
import mx.zentemi.yuhmu.data.afterLesson
import mx.zentemi.yuhmu.data.withBadges
import mx.zentemi.yuhmu.model.ChallengeResult
import mx.zentemi.yuhmu.ui.theme.YuhmuTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FirstAchievementResultTest {
    @get:Rule val compose = createComposeRule()

    @Test fun firstBadgeIsShownAndContinueClosesTheResultOnASmallScreen() {
        val result = ChallengeResult(4, 4, 40, 0, 4, coinsAward = 25)
        val progress = UserProgress().afterLesson("cuerpo_1", "cuerpo", listOf("cuerpo_001"), result).withBadges()
        val actions = mutableListOf<String>()
        compose.setContent {
            YuhmuTheme(dark = true) {
                Box(Modifier.size(320.dp, 380.dp)) {
                    ResultContent(
                        result,
                        onClose = { actions.add("close") },
                        pendingAchievementIDs = progress.badges.toList(),
                        onClearAchievements = { actions.add("clear") }
                    )
                }
            }
        }
        val continueButton = compose.onNodeWithText("Continuar", ignoreCase = true)
        continueButton.assertIsDisplayed()
        compose.onNodeWithText("Primer paso").performScrollTo().assertIsDisplayed()
        continueButton.performClick()
        compose.runOnIdle { assertEquals(listOf("clear", "close"), actions) }
    }
}
