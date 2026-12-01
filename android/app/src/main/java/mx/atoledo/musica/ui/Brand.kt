package mx.atoledo.musica.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

// ---------------------------------------------------------------- logo

// Mismas formas que res/drawable/ic_launcher_foreground.xml (lienzo de 108)
private val folderBack = PathParser().parsePathString(
    "M30,39a5,5 0,0 1,5 -5h10.5c1.3,0 2.4,0.6 3.2,1.6L52,39h21a5,5 0,0 1,5 5v25a5,5 0,0 1,-5 5H35a5,5 0,0 1,-5 -5Z"
).toPath()
private val folderFront = PathParser().parsePathString(
    "M30,48a4,4 0,0 1,4 -4h40a4,4 0,0 1,4 4v21a5,5 0,0 1,-5 5H35a5,5 0,0 1,-5 -5Z"
).toPath()
private val logoWave = PathParser().parsePathString("M36.5,59q2,-5 4,0t4,0t4,0t4,0t4,0").toPath()

/** Logo de la app dibujado con los colores del tema activo. */
@Composable
fun AppLogo(modifier: Modifier = Modifier) {
    val a1 = MaterialTheme.colorScheme.primary
    val a2 = MaterialTheme.colorScheme.tertiary
    Canvas(modifier) {
        // La carpeta ocupa x 30..78 y y 34..74 del lienzo original
        val s = minOf(size.width / 48f, size.height / 40f)
        withTransform({
            translate((size.width - 48f * s) / 2f, (size.height - 40f * s) / 2f)
            scale(s, s, Offset.Zero)
            translate(-30f, -34f)
        }) {
            drawPath(
                folderBack,
                Brush.linearGradient(
                    listOf(lerp(a1, Color.Black, 0.3f), lerp(a2, Color.Black, 0.35f)),
                    start = Offset(30f, 34f), end = Offset(78f, 74f),
                ),
            )
            drawPath(
                folderFront,
                Brush.linearGradient(
                    listOf(lerp(a1, Color.White, 0.12f), a1, lerp(a1, a2, 0.75f)),
                    start = Offset(30f, 44f), end = Offset(78f, 74f),
                ),
            )
            drawPath(logoWave, Color.White, style = Stroke(3f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawLine(Color.White.copy(alpha = 0.5f), Offset(65f, 59f), Offset(71.5f, 59f), 3f, StrokeCap.Round)
            drawLine(Color.White, Offset(60.8f, 52.5f), Offset(60.8f, 65.5f), 3.4f, StrokeCap.Round)
        }
    }
}

// ---------------------------------------------------------------- linea de tiempo

/**
 * Barra de progreso ondulada, como la de la notificación de Android 13+.
 * Lo escuchado ondula mientras suena; en pausa o al arrastrar se aplana.
 */
@Composable
fun WavySeekBar(
    progress: Float,
    playing: Boolean,
    onSeek: (Float) -> Unit,
    onSeekFinished: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f),
) {
    var dragging by remember { mutableStateOf(false) }
    val amplitude = animateFloatAsState(
        targetValue = if (playing && !dragging) 1f else 0f,
        animationSpec = tween(450),
        label = "amplitud",
    )
    // La fase solo avanza mientras suena, para no gastar cuadros en pausa
    val phase = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing, dragging) {
        if (!playing || dragging) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                phase.floatValue = (phase.floatValue + (now - last) / 1_600_000_000f) % 1f
                last = now
            }
        }
    }
    val seek by rememberUpdatedState(onSeek)
    val finish by rememberUpdatedState(onSeekFinished)
    val p = progress.coerceIn(0f, 1f)

    Canvas(
        modifier
            .fillMaxWidth()
            .height(36.dp)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(p, 0f..1f)
                setProgress { v -> seek(v.coerceIn(0f, 1f)); finish(); true }
            }
            .pointerInput(Unit) {
                val inset = 4.dp.toPx()
                fun frac(x: Float) = ((x - inset) / (size.width - 2 * inset)).coerceIn(0f, 1f)
                detectTapGestures { seek(frac(it.x)); finish() }
            }
            .pointerInput(Unit) {
                val inset = 4.dp.toPx()
                fun frac(x: Float) = ((x - inset) / (size.width - 2 * inset)).coerceIn(0f, 1f)
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true; seek(frac(it.x)) },
                    onDragEnd = { dragging = false; finish() },
                    onDragCancel = { dragging = false; finish() },
                ) { change, _ ->
                    change.consume()
                    seek(frac(change.position.x))
                }
            },
    ) {
        val inset = 4.dp.toPx()
        val stroke = 4.dp.toPx()
        val gap = 6.dp.toPx()
        val start = inset
        val end = size.width - inset
        val cx = start + (end - start) * p
        val cy = size.height / 2f
        val amp = 3.5.dp.toPx() * amplitude.value
        val wavelength = 26.dp.toPx()
        val ph = phase.floatValue

        // Lo escuchado: onda
        val waveEnd = cx - gap
        if (waveEnd > start) {
            val path = Path()
            val step = 1.5f
            var x = start
            path.moveTo(x, cy + amp * sin(2f * PI.toFloat() * (x / wavelength - ph)))
            while (x < waveEnd) {
                x = minOf(x + step, waveEnd)
                path.lineTo(x, cy + amp * sin(2f * PI.toFloat() * (x / wavelength - ph)))
            }
            drawPath(path, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        // Lo que falta: línea recta
        if (cx + gap < end) {
            drawLine(trackColor, Offset(cx + gap, cy), Offset(end, cy), stroke, StrokeCap.Round)
        }
        // Marcador de posición
        val h = if (dragging) 14.dp.toPx() else 11.dp.toPx()
        drawLine(color, Offset(cx, cy - h), Offset(cx, cy + h), 5.dp.toPx(), StrokeCap.Round)
    }
}
