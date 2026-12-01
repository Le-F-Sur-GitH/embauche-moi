package io.github.lefsurgith.target.core.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

private val BgNavy = Color(0xFF0B1A45)
private val Pipe = Color(0xFF16245A)
private val PipeLight = Color(0xFF223060)
private val BlueTank = Color(0xFF1F5BFF)
private val BlueTop = Color(0xFF3A78FF)
private val BlueBottom = Color(0xFF1A4BD6)
private val Rivet = Color(0xFF7FB2FF)
private val Yellow = Color(0xFFFFD23F)
private val YellowLight = Color(0xFFFFE27A)
private val YellowDark = Color(0xFFE0B000)
private val Sky = Color(0xFF4FB4FF)
private val Light = Color(0xFF7FB2FF)
private val Paper = Color(0xFFF4F6FC)
private val Smoke = Color(0xFFC9D3EE)
private val Red = Color(0xFFE5484D)
private val RedLight = Color(0xFFFF6B6F)
private val MintLed = Color(0xFF4FE3B5)
private val Black = Color(0xFF10131F)

/**
 * The "usine à gaz" shown while the search runs: a machine nobody understands that swallows
 * companies, churns, and fires application letters. Pure drawing, one frame clock, 360 x 340 units.
 */
@Composable
fun HiringMachine(modifier: Modifier = Modifier) {
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { time = (it - start) / 1_000_000_000f }
    }
    Canvas(
        modifier.semantics {
            contentDescription = "Une machine pleine de tuyaux et d'engrenages avale des entreprises, " +
                "mouline à toute vitesse et crache des lettres de candidature"
        },
    ) {
        val k = min(size.width / W, size.height / H)
        translate((size.width - W * k) / 2, (size.height - H * k) / 2) {
            scale(k, k, pivot = Offset.Zero) { machine(time) }
        }
    }
}

private const val W = 360f
private const val H = 340f

/** 0..1 position in a cycle of [period] seconds, shifted by [delay]. */
private fun phase(t: Float, period: Float, delay: Float = 0f): Float {
    val x = ((t + delay) % period) / period
    return if (x < 0) x + 1 else x
}

private fun ease(x: Float) = (1 - kotlin.math.cos(x * PI.toFloat())) / 2

private fun DrawScope.machine(t: Float) {
    drawRect(BgNavy, size = Size(W, H))
    drawRect(
        androidx.compose.ui.graphics.Brush.radialGradient(
            listOf(Color(0xFF2F66E8).copy(alpha = 0.45f), BgNavy.copy(alpha = 0f)),
            center = Offset(180f, 150f),
            radius = 190f,
        ),
        size = Size(W, H),
    )

    // Companies falling into the funnel.
    listOf(0f to 50f, 0.5f to 72f, 1f to 60f).forEach { (d, x) ->
        val p = phase(t, 1.5f, -d)
        val a = when {
            p < 0.15f -> p / 0.15f
            p > 0.7f -> 1 - (p - 0.7f) / 0.3f
            else -> 1f
        }
        building(x, 28f - 46f + 100f * p * p, -12f + 22f * p, a)
    }

    val shake = Offset(sin(t * 45f) * 0.7f, sin(t * 39f + 1f) * 0.6f)
    translate(shake.x, shake.y) {
        // Funnel and pipe from the funnel.
        drawPath(poly(24f to 58f, 106f to 58f, 84f to 104f, 46f to 104f), Yellow)
        drawPath(poly(24f to 58f, 106f to 58f, 102f to 66f, 28f to 66f), YellowLight)
        pipe(listOf(65f to 104f, 65f to 146f, 112f to 146f), Yellow, t)

        // Score screen with bouncing bars.
        drawRoundRect(Pipe, Offset(104f, 196f), Size(64f, 58f), CornerRadius(10f))
        drawRoundRect(BgNavy, Offset(112f, 204f), Size(48f, 36f), CornerRadius(5f))
        listOf(0f, 0.15f, 0.3f, 0.45f).forEachIndexed { i, d ->
            val h = 22f * (0.3f + 0.7f * (0.5f - 0.5f * kotlin.math.cos(2 * PI.toFloat() * phase(t, 0.7f, -d))))
            drawRoundRect(
                if (i ==
                    2
                ) {
                    Yellow
                } else {
                    MintLed
                },
                Offset(117f + 10f * i, 236f - h),
                Size(7f, h),
                CornerRadius(2f),
            )
        }

        // Chimney and smoke.
        drawRoundRect(Pipe, Offset(204f, 40f), Size(26f, 60f), CornerRadius(4f))
        drawRoundRect(PipeLight, Offset(200f, 36f), Size(34f, 10f), CornerRadius(3f))
        listOf(0f to 10f, 0.6f to 12f, 1.2f to 9f).forEach { (d, r) ->
            val p = phase(t, 1.8f, -d)
            val a = if (p < 0.15f) p / 0.15f * 0.95f else 0.95f * (1 - (p - 0.15f) / 0.85f)
            drawCircle(
                Smoke.copy(alpha = a.coerceIn(0f, 1f)),
                r * (0.4f + 1.3f * p),
                Offset(
                    217f - 22f * p,
                    30f - 58f * p,
                ),
            )
        }

        // Boiler.
        drawRoundRect(BlueTank, Offset(112f, 92f), Size(150f, 110f), CornerRadius(22f))
        drawRoundRect(BlueTop, Offset(112f, 92f), Size(150f, 20f), CornerRadius(10f))
        drawRoundRect(BlueBottom, Offset(112f, 186f), Size(150f, 16f), CornerRadius(8f))
        listOf(122f to 102f, 252f to 102f, 122f to 192f, 252f to 192f).forEach { (x, y) ->
            drawCircle(Rivet, 2.6f, Offset(x, y))
        }

        // Pressure gauge, needle deep in the red.
        drawCircle(Paper, 17f, Offset(143f, 132f))
        drawArc(Red, -40f, 70f, false, Offset(128f, 117f), Size(30f, 30f), style = Stroke(4f, cap = StrokeCap.Round))
        val needle = listOf(-50f, 38f, 26f, 52f, 30f, 58f, -50f)
        val stops = listOf(0f, 0.3f, 0.38f, 0.46f, 0.6f, 0.75f, 1f)
        val np = phase(t, 1.6f)
        val seg = stops.indexOfLast { it <= np }.coerceIn(0, stops.size - 2)
        val local = ease((np - stops[seg]) / (stops[seg + 1] - stops[seg]))
        val angle = needle[seg] + (needle[seg + 1] - needle[seg]) * local
        rotate(angle, pivot = Offset(143f, 132f)) {
            drawLine(Black, Offset(143f, 132f), Offset(143f, 119f), 3f, StrokeCap.Round)
        }
        drawCircle(Black, 3f, Offset(143f, 132f))

        // Porthole with bubbles.
        drawCircle(Pipe, 25f, Offset(190f, 168f))
        drawCircle(BgNavy, 20f, Offset(190f, 168f))
        clipPath(Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(190f, 168f), 20f)) }) {
            listOf(Triple(182f, 4f, 0f), Triple(195f, 5f, 0.4f), Triple(188f, 3f, 0.8f), Triple(200f, 3.5f, 0.2f))
                .forEachIndexed { i, (x, r, d) ->
                    val p = phase(t, 1.2f, -d)
                    val a = if (p < 0.25f) p / 0.25f else 1 - (p - 0.25f) / 0.75f
                    drawCircle((if (i == 3) Yellow else Sky).copy(alpha = a), r, Offset(x, 180f + 16f - 38f * p))
                }
        }
        drawCircle(Rivet, 20f, Offset(190f, 168f), style = Stroke(2f))

        // Blinking lights.
        val leds = listOf(MintLed, Yellow, Red, Yellow, MintLed, Sky)
        leds.forEachIndexed { i, c ->
            val p = phase(t, 0.9f, -0.15f * i)
            val a = 0.25f + 0.75f * (0.5f - 0.5f * kotlin.math.cos(2 * PI.toFloat() * p))
            drawCircle(c.copy(alpha = a), 4f, Offset(226f + 12f * (i % 3), 128f + 12f * (i / 3)))
        }

        // Steam jet on the left side, now and then.
        val jp = phase(t, 2.6f)
        if (jp in 0.55f..0.85f) {
            val s = ((jp - 0.55f) / 0.3f)
            val a = if (s < 0.25f) s / 0.25f else 1 - (s - 0.25f) / 0.75f
            drawPath(
                Path().apply {
                    moveTo(112f, 160f)
                    quadraticTo(112f - 18f * (0.5f + s), 156f, 112f - 34f * (0.5f + s), 166f)
                    quadraticTo(112f - 18f * (0.5f + s), 168f, 112f, 172f)
                    close()
                },
                Color(0xFFDCE3F5).copy(alpha = a.coerceIn(0f, 1f)),
            )
        }

        // Gears.
        drawLine(Pipe, Offset(262f, 112f), Offset(286f, 112f), 12f)
        gear(Offset(296f, 100f), 30f, Yellow, YellowDark, t * 150f)
        gear(Offset(322f, 152f), 18f, Sky, Color(0xFF3F95E0), -t * 257f)
        gear(Offset(276f, 160f), 22f, Light, Color(0xFF5A8FE0), -t * 200f)
        spark(Offset(311f, 137f), 6f, Yellow, phase(t, 1.3f))
        spark(Offset(264f, 138f), 4f, Color.White, phase(t, 1.3f, -0.6f))

        // Piston.
        drawRoundRect(Pipe, Offset(300f, 186f), Size(30f, 44f), CornerRadius(5f))
        val py = -18f * (0.5f - 0.5f * kotlin.math.cos(2 * PI.toFloat() * phase(t, 0.5f)))
        drawRoundRect(Smoke, Offset(311f, 168f + py), Size(8f, 30f), CornerRadius(3f))
        drawRoundRect(Red, Offset(304f, 162f + py), Size(22f, 10f), CornerRadius(3f))

        // Antenna with waves.
        drawLine(Smoke, Offset(327f, 40f), Offset(327f, 70f), 3f, StrokeCap.Round)
        drawCircle(Red, 4f, Offset(327f, 38f))
        listOf(0f to 6f, 0.45f to 12f).forEach { (d, r) ->
            val p = phase(t, 1.4f, -d)
            val a = if (p < 0.3f) p / 0.3f else 1 - (p - 0.3f) / 0.7f
            drawArc(
                MintLed.copy(alpha = a),
                -60f,
                120f,
                false,
                Offset(327f - r * (0.3f + 1.1f * p), 39f - r * (0.3f + 1.1f * p)),
                Size(2 * r * (0.3f + 1.1f * p), 2 * r * (0.3f + 1.1f * p)),
                style = Stroke(2.4f, cap = StrokeCap.Round),
            )
        }

        // Pipe from the boiler to the belt.
        pipe(listOf(187f to 202f, 187f to 250f), Paper, t)
    }

    // Conveyor belt carrying letters.
    drawRoundRect(Pipe, Offset(16f, 262f), Size(270f, 22f), CornerRadius(11f))
    drawLine(
        Color(0xFF2C418A),
        Offset(28f, 263f),
        Offset(276f, 263f),
        2f,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), t * 40f),
    )
    listOf(30f, 150f, 272f).forEach { x ->
        drawCircle(PipeLight, 8f, Offset(x, 273f))
        drawCircle(Light, 8f, Offset(x, 273f), style = Stroke(2f))
        rotate(t * 400f, pivot = Offset(x, 273f)) {
            drawLine(Light, Offset(x, 265f), Offset(x, 281f), 2f)
        }
    }
    listOf(0f, 0.8f, 1.6f).forEach { d ->
        envelope(Offset(46f + 212f * phase(t, 2.4f, d), 254f), 0f, 1f, 1f)
    }

    // Cannon firing letters out of the screen.
    val rp = phase(t, 1.2f)
    val recoil = when {
        rp < 0.06f -> rp / 0.06f
        rp < 0.2f -> 1 - (rp - 0.06f) / 0.14f
        else -> 0f
    }
    translate(-4f * recoil, 3f * recoil) {
        drawPath(poly(282f to 252f, 330f to 222f, 340f to 238f, 292f to 268f), Red)
        drawPath(poly(282f to 252f, 330f to 222f, 333f to 227f, 285f to 257f), RedLight)
        drawCircle(Pipe, 14f, Offset(290f, 266f))
        drawCircle(Light, 5f, Offset(290f, 266f))
    }
    listOf(0f, 0.4f, 0.8f).forEach { d ->
        val p = phase(t, 1.2f, -d)
        val e = 1 - (1 - p) * (1 - p)
        val a = if (p < 0.08f) p / 0.08f else 1 - (p - 0.08f) / 0.92f
        envelope(Offset(334f + 70f * e, 228f - 150f * e), -60f * e, 1 - 0.3f * e, a)
    }

    drawRect(Color(0xFF0A1538), Offset(0f, 300f), Size(W, 40f))
    drawRect(Color(0xFF1A2858), Offset(0f, 300f), Size(W, 3f))
}

private fun poly(vararg points: Pair<Float, Float>) = Path().apply {
    moveTo(points[0].first, points[0].second)
    points.drop(1).forEach { (x, y) -> lineTo(x, y) }
    close()
}

private fun DrawScope.pipe(points: List<Pair<Float, Float>>, flow: Color, t: Float) {
    val path = Path().apply {
        moveTo(points[0].first, points[0].second)
        points.drop(1).forEach { (x, y) -> lineTo(x, y) }
    }
    drawPath(path, Pipe, style = Stroke(16f, join = StrokeJoin.Round))
    drawPath(
        path,
        flow,
        style = Stroke(
            5f,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), -t * 56f),
        ),
    )
}

private fun DrawScope.gear(c: Offset, r: Float, color: Color, spoke: Color, angle: Float) {
    rotate(angle, pivot = c) {
        val teeth = (r * 0.9f).toInt().coerceAtLeast(8)
        val circumference = 2 * PI.toFloat() * r
        val unit = circumference / teeth
        drawCircle(
            color,
            r,
            c,
            style = Stroke(r * 0.33f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(unit * 0.55f, unit * 0.45f))),
        )
        drawCircle(color, r * 0.87f, c)
        drawCircle(BgNavy, r * 0.34f, c)
        drawLine(spoke, Offset(c.x, c.y - r * 0.75f), Offset(c.x, c.y - r * 0.42f), 4f, StrokeCap.Round)
        drawLine(spoke, Offset(c.x, c.y + r * 0.42f), Offset(c.x, c.y + r * 0.75f), 4f, StrokeCap.Round)
    }
}

private fun DrawScope.spark(c: Offset, r: Float, color: Color, p: Float) {
    val s = when {
        p < 0.6f -> 0f
        p < 0.7f -> (p - 0.6f) / 0.1f * 1.2f
        p < 0.85f -> 1.2f - (p - 0.7f) / 0.15f * 0.6f
        else -> 0.6f * (1 - (p - 0.85f) / 0.15f)
    }
    if (s <= 0f) return
    val path = Path().apply {
        moveTo(c.x, c.y - r * s)
        lineTo(c.x + r * 0.3f * s, c.y - r * 0.3f * s)
        lineTo(c.x + r * s, c.y)
        lineTo(c.x + r * 0.3f * s, c.y + r * 0.3f * s)
        lineTo(c.x, c.y + r * s)
        lineTo(c.x - r * 0.3f * s, c.y + r * 0.3f * s)
        lineTo(c.x - r * s, c.y)
        lineTo(c.x - r * 0.3f * s, c.y - r * 0.3f * s)
        close()
    }
    drawPath(path, color.copy(alpha = min(1f, s)))
}

private fun DrawScope.envelope(c: Offset, angle: Float, scale: Float, alpha: Float) {
    if (alpha <= 0f) return
    rotate(angle, pivot = c) {
        val w = 20f * scale
        val h = 14f * scale
        drawRoundRect(Paper.copy(alpha = alpha), Offset(c.x - w / 2, c.y - h / 2), Size(w, h), CornerRadius(2.5f))
        drawPath(
            Path().apply {
                moveTo(c.x - w / 2, c.y - h / 2 + 1)
                lineTo(c.x, c.y + h * 0.1f)
                lineTo(c.x + w / 2, c.y - h / 2 + 1)
            },
            BlueTank.copy(alpha = alpha),
            style = Stroke(1.8f, join = StrokeJoin.Round),
        )
    }
}

private fun DrawScope.building(x: Float, y: Float, angle: Float, alpha: Float) {
    if (alpha <= 0f) return
    rotate(angle, pivot = Offset(x, y)) {
        drawRoundRect(Sky.copy(alpha = alpha), Offset(x - 6, y - 9), Size(12f, 18f), CornerRadius(2f))
        listOf(-3.5f to -6f, 1f to -6f, -3.5f to -1.5f, 1f to -1.5f).forEach { (dx, dy) ->
            drawRect(BgNavy.copy(alpha = alpha), Offset(x + dx, y + dy), Size(2.5f, 2.5f))
        }
        drawRect(BgNavy.copy(alpha = alpha), Offset(x - 1.2f, y + 3.5f), Size(2.4f, 5.5f))
    }
}
