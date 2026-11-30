package mx.zentemi.yuhmu.ui.profile

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
class LogoutConfirmationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun cancellingKeepsTheSessionAndConfirmingWaitsForTheSave() {
        val showDialog = mutableStateOf(true)
        val saving = mutableStateOf(false)
        val saveFailed = mutableStateOf(false)
        var confirmations = 0
        compose.setContent {
            YuhmuTheme(dark = true) {
                if (showDialog.value) LogoutConfirmationDialog(
                    saving = saving.value,
                    saveFailed = saveFailed.value,
                    hasBackup = true,
                    onDismiss = { showDialog.value = false },
                    onConfirm = {
                        confirmations++
                        saving.value = true
                    },
                )
            }
        }

        compose.onNodeWithText("¿Quieres cerrar sesión?").assertIsDisplayed()
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNodeWithText("¿Quieres cerrar sesión?").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(0, confirmations)
            showDialog.value = true
        }

        compose.onNodeWithText("Cerrar sesión").performClick()
        compose.onNodeWithText("Guardando tu progreso…").assertIsDisplayed()
        compose.onNodeWithText("Cerrar sesión").assertIsNotEnabled()
        compose.onNodeWithText("Cancelar").assertIsNotEnabled()
        compose.runOnIdle {
            assertEquals(1, confirmations)
            saving.value = false
            saveFailed.value = true
        }
        compose.onNodeWithText("No se pudo guardar tu progreso. Tu sesión sigue abierta. Vuelve a intentarlo.").assertIsDisplayed()
    }
}
