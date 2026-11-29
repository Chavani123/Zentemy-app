package mx.zentemi.yuhmu.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import mx.zentemi.yuhmu.model.AppCharacter
import mx.zentemi.yuhmu.ui.theme.Brand

@Composable
internal fun PracticePrompt(
    text: String,
    mood: Mood,
    character: AppCharacter = AppCharacter.RABBIT,
    isInstruction: Boolean = false,
    action: (@Composable () -> Unit)? = null
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Mascot(size = 88.dp, mood = mood, character = character)
        val shape = RoundedCornerShape(18.dp)
        Row(
            Modifier.weight(1f).background(Brand.surface, shape).border(2.dp, Brand.lavender, shape).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text, Modifier.weight(1f),
                fontSize = if (isInstruction) 16.sp else 26.sp,
                fontWeight = if (isInstruction) FontWeight.Bold else FontWeight.ExtraBold,
                color = if (isInstruction) Brand.ink else Brand.purpleText
            )
            action?.invoke()
        }
    }
}

@Composable
internal fun PracticeContext(clue: String, note: String? = null) {
    Column(Modifier.fillMaxWidth().card(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("PISTA EN CONTEXTO", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = Brand.accentText, letterSpacing = 0.8.sp)
        Text(clue, fontSize = 15.sp, lineHeight = 21.sp, color = Brand.ink)
        if (!note.isNullOrBlank() && note != clue) {
            Text(note, fontSize = 13.sp, lineHeight = 18.sp, color = Brand.purpleText)
        }
    }
}
