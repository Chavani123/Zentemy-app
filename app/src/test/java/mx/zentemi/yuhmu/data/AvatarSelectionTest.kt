package mx.zentemi.yuhmu.data

import mx.zentemi.yuhmu.model.AppCharacter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarSelectionTest {
    @Test
    fun lockedOrUnknownSelectionUsesStarterCharacter() {
        val progress = UserProgress(selectedAvatar = "rabbit", ownedSkins = setOf("corn"))
        assertFalse(progress.canUseCharacter(AppCharacter.RABBIT))
        assertEquals(AppCharacter.JAR, progress.avatarCharacter())
        assertEquals(AppCharacter.JAR, progress.copy(selectedAvatar = "unknown").avatarCharacter())
        assertTrue(progress.canUseCharacter(AppCharacter.JAR))
    }

    @Test
    fun purchasedCharacterAppearsOnlyAfterSelection() {
        val progress = UserProgress(ownedSkins = setOf("jar", "colibri", "rabbit"))
        assertEquals(AppCharacter.JAR, progress.avatarCharacter())
        assertEquals(AppCharacter.COLIBRI, progress.copy(selectedAvatar = "colibri").avatarCharacter())
    }
}
