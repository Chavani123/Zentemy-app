package mx.zentemi.yuhmu.ui.learn

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import mx.zentemi.yuhmu.ui.theme.Brand

@Composable
internal fun LearningPathBackdrop(modifier: Modifier = Modifier) {
    val dark = Brand.isDark
    val sky = if (dark) Color(0xFF241831) else Color(0xFFF7EFFF)
    val meadow = if (dark) Color(0xFF172724) else Color(0xFFEAF7E7)
    val detail = if (dark) Color(0xFF9EBEA6) else Color(0xFF5B926F)

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(listOf(sky, meadow), endY = h.coerceAtLeast(1f)))
        fun hill(y: Float, offset: Float, color: Color) {
            val shape = Path().apply {
                moveTo(0f, h * y)
                cubicTo(w * 0.22f, h * (y - offset), w * 0.45f, h * (y + offset), w, h * (y - offset * 0.7f))
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(shape, color)
        }
        hill(0.53f, 0.12f, detail.copy(alpha = 0.07f))
        hill(0.77f, -0.09f, detail.copy(alpha = 0.09f))

        val spacing = 105.dp.toPx()
        val leaf = 12.dp.toPx()
        for (row in 0..(h / spacing).toInt()) {
            val x = w * if (row % 2 == 0) 0.10f else 0.90f
            val y = row * spacing + spacing * 0.43f
            val sprout = Path().apply {
                moveTo(x, y + leaf)
                quadraticTo(x, y, x + leaf * 0.8f, y - leaf)
                moveTo(x, y + leaf * 0.35f)
                quadraticTo(x - leaf, y + leaf * 0.1f, x - leaf * 0.7f, y - leaf * 0.8f)
            }
            drawPath(sprout, detail.copy(alpha = 0.22f), style = Stroke(1.5.dp.toPx()))
            drawCircle(detail.copy(alpha = 0.16f), radius = 2.dp.toPx(), center = Offset(w - x, y + leaf))
        }
    }
}
