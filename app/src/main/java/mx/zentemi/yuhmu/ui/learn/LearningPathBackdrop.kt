package mx.zentemi.yuhmu.ui.learn

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import mx.zentemi.yuhmu.R
import mx.zentemi.yuhmu.ui.theme.Brand

@Composable
internal fun LearningPathBackdrop(modifier: Modifier = Modifier) {
    val dark = Brand.isDark
    Box(modifier.background(Brand.bg)) {
        Image(
            painter = painterResource(R.drawable.learning_path_background),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().alpha(if (dark) 0.10f else 0.40f),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brand.bg.copy(alpha = if (dark) 0.78f else 0.22f),
            ),
        )
    }
}
