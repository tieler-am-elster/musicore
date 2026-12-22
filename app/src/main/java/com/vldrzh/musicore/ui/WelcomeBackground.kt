package com.vldrzh.musicore.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.translate
import com.vldrzh.musicore.NoiseMode
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

private const val TILE = 256

/** Static grey noise, tiled and shifted by the drawing code to make it shimmer. */
private fun noiseTile() = Bitmap.createBitmap(
    IntArray(TILE * TILE) {
        val grey = Random.nextInt(256)
        (255 shl 24) or (grey shl 16) or (grey shl 8) or grey
    },
    TILE, TILE, Bitmap.Config.ARGB_8888,
).asImageBitmap()

/**
 * Soft colour clouds drifting slowly under a film of grain that never stops changing.
 * Draws nothing when [mode] is off.
 */
@Composable
fun WelcomeBackground(mode: NoiseMode, modifier: Modifier = Modifier) {
    if (mode == NoiseMode.OFF) return
    val scheme = MaterialTheme.colorScheme
    val colours = listOf(scheme.primary, scheme.tertiary, scheme.secondary)
    val tile = remember { noiseTile() }
    val grain = remember(tile) { ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated)) }
    // Frame time in milliseconds. It is only read while drawing, so a new frame redraws without recomposing.
    var now by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        val start = withFrameNanosCompat()
        while (true) now = (withFrameNanosCompat() - start) / 1_000_000
    }
    val lively = mode == NoiseMode.LIVELY
    val cloudAlpha = if (lively) .2f else .1f
    val grainAlpha = if (lively) .06f else .03f
    val speed = if (lively) .8f else .4f
    Canvas(modifier.fillMaxSize().clipToBounds()) {
        val t = now / 1000f * speed
        val reach = max(size.width, size.height) * .75f
        colours.forEachIndexed { i, colour ->
            val phase = i * 2.1f
            val centre = Offset(
                size.width * (.5f + .38f * sin(t * .21f + phase)),
                size.height * (.5f + .34f * cos(t * .17f + phase * 1.7f)),
            )
            drawRect(
                Brush.radialGradient(
                    // Eases out in steps so there is no visible rim.
                    listOf(
                        colour.copy(alpha = cloudAlpha),
                        colour.copy(alpha = cloudAlpha * .6f),
                        colour.copy(alpha = cloudAlpha * .25f),
                        colour.copy(alpha = cloudAlpha * .06f),
                        Color.Transparent,
                    ),
                    centre,
                    reach * (.8f + .2f * sin(t * .13f + phase)),
                ),
            )
        }
        // A new grain pattern about six times a second.
        val step = now / 160
        val random = Random(step)
        translate(-random.nextInt(TILE).toFloat(), -random.nextInt(TILE).toFloat()) {
            drawRect(grain, Offset.Zero, size.copy(size.width + TILE, size.height + TILE), alpha = grainAlpha)
        }
    }
}

private suspend fun withFrameNanosCompat(): Long = androidx.compose.runtime.withFrameNanos { it }
