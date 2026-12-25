package com.thangkieu.purrpet.ui

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.thangkieu.purrpet.R

/** About a fifth of the screen, as in the other Purr apps. */
@Composable
private fun coverHeight() = (LocalConfiguration.current.screenHeightDp * .18f).dp.coerceIn(84.dp, 200.dp)

/** The Purr suite's painted cover: a pastel sky, a sun, two hills and the cat peeking over them. */
@Composable
fun PurrCover(modifier: Modifier = Modifier) {
    val dark = LocalDark.current
    // The cat blinks (a quick squeeze) every few seconds. Android's Remove animations setting stops it.
    val blink by rememberInfiniteTransition(label = "cover").animateFloat(
        1f, 1f,
        infiniteRepeatable(keyframes {
            durationMillis = 4000
            1f at 3700
            0.86f at 3800
            1f at 3900
        }),
        label = "blink",
    )
    Box(modifier.fillMaxWidth().height(coverHeight()).clip(MaterialTheme.shapes.large)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Brush.verticalGradient(if (dark) listOf(Color(0xFF30354E), Color(0xFF66556C)) else listOf(Pastel.Sky, Pastel.Lavender, Pastel.Peach)))
            drawCircle(if (dark) Color(0xFFF4EBD0) else Pastel.Butter, h * .16f, Offset(w * .74f, h * .29f))
            drawCircle(if (dark) Color(0xFF434A60) else Pastel.Neutral, w * .76f, Offset(w * .82f, h * .59f + w * .76f))
            drawCircle(if (dark) Color(0xFF284445) else Pastel.Sage, w, Offset(w * .1f, h * .63f + w))
        }
        Image(
            painterResource(R.drawable.ic_cat_calm_peek),
            contentDescription = null,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxHeight(.71f).graphicsLayer {
                scaleY = blink
                transformOrigin = TransformOrigin(0.5f, 1f)
            },
            alignment = Alignment.BottomCenter,
        )
    }
}
