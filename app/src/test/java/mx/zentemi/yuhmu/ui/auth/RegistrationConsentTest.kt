package mx.zentemi.yuhmu.ui.auth

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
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
class RegistrationConsentTest {
    @get:Rule val compose = createComposeRule()

    @Test fun registrationWaitsForAcceptanceAndBackPreservesTheForm() {
        val registrations = mutableListOf<List<String>>()
        compose.setContent {
            YuhmuTheme(dark = true) {
                RegisterScreen(busy = false, error = null, onBack = {}, onClearError = {}) { username, name, _, password ->
                    registrations.add(listOf(username, name, password))
                }
            }
        }

        fun fillField(label: String, value: String) {
            compose.onNodeWithText(label).performScrollTo().performTextInput(value)
        }

        fillField("¿Cómo te llamamos?", "Explorador")
        fillField("Nombre de usuario", "explora_test")
        fillField("Contraseña", "Milpa2026")
        fillField("Repite la contraseña", "Milpa2026")
        val continueButton = compose.onNodeWithText("Continuar", ignoreCase = true)
        continueButton.performScrollTo().performClick()

        val createButton = compose.onNodeWithText("Crear cuenta", ignoreCase = true)
        val consent = compose.onNodeWithText("Acepto los Términos y condiciones y el Aviso de privacidad")
        createButton.performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Términos y condiciones").performScrollTo().performClick()
        compose.onNodeWithText("1. Bienvenida a Zentemi").assertIsDisplayed()
        compose.onNodeWithText("Cerrar").performClick()
        compose.onNodeWithText("Aviso de privacidad").performScrollTo().performClick()
        compose.onNodeWithText("1. Quién es responsable del tratamiento").assertIsDisplayed()
        compose.onNodeWithText("Cerrar").performClick()
        createButton.performScrollTo().assertIsNotEnabled()
        compose.runOnIdle { assertEquals(emptyList<List<String>>(), registrations) }

        consent.performScrollTo().performClick()
        createButton.performScrollTo().assertIsEnabled()
        compose.onNode(hasContentDescription("Atrás")).performClick()
        continueButton.performScrollTo().performClick()
        createButton.performScrollTo().assertIsNotEnabled()

        consent.performScrollTo().performClick()
        createButton.performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(listOf(listOf("explora_test", "Explorador", "Milpa2026")), registrations) }
    }
}
