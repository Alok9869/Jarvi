package com.jarvis.assistant.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.jarvis.assistant.ui.theme.LocalJarvisColors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class OrbState { IDLE, LISTENING, PROCESSING, SPEAKING, SUCCESS, ERROR }

private class Particle(val theta: Float, val phi: Float, val radius: Float, val speed: Float, val size: Float)

/**
 * The animated JARVIS core, drawn every frame on a Canvas: a shaded sphere with rotating
 * meridians, concentric dashed rings, orbiting 3-D particles, listening waves driven by the
 * microphone level and a speech waveform driven by TTS word boundaries.
 *
 * Animation stops while the app is not in the foreground. [intensity] (0..1) scales particle
 * count and motion; [lowPower] draws only the core and one ring.
 */
@Composable
fun JarvisOrb(
    state: OrbState,
    modifier: Modifier = Modifier,
    micLevel: Float = 0f,
    wordTick: Int = 0,
    intensity: Float = 0.8f,
    lowPower: Boolean = false,
) {
    val colors = LocalJarvisColors.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = lifecycle.isAtLeast(Lifecycle.State.STARTED)

    val time = remember { mutableFloatStateOf(0f) }
    val speedTarget = when (state) {
        OrbState.PROCESSING -> 3.2f
        OrbState.LISTENING -> 1.6f
        OrbState.SPEAKING -> 1.4f
        else -> 1f
    }
    val speed = remember { Animatable(1f) }
    LaunchedEffect(speedTarget) { speed.animateTo(speedTarget, tween(600)) }

    LaunchedEffect(active, lowPower) {
        if (!active) return@LaunchedEffect
        var last = 0L
        while (true) {
            withInfiniteAnimationFrameNanos { now ->
                if (last != 0L) {
                    val dt = ((now - last) / 1_000_000_000f).coerceAtMost(0.05f)
                    time.floatValue += dt * speed.value
                }
                last = now
            }
        }
    }

    // Speech pulse decays between word boundaries.
    val speechPulse = remember { Animatable(0f) }
    LaunchedEffect(wordTick) {
        if (state == OrbState.SPEAKING) {
            speechPulse.snapTo(1f)
            speechPulse.animateTo(0.15f, tween(420))
        }
    }
    LaunchedEffect(state) { if (state != OrbState.SPEAKING) speechPulse.animateTo(0f, tween(300)) else speechPulse.animateTo(0.5f, tween(200)) }

    // Success / error flash.
    val flash = remember { Animatable(0f) }
    LaunchedEffect(state) {
        if (state == OrbState.SUCCESS || state == OrbState.ERROR) {
            flash.snapTo(1f)
            flash.animateTo(0f, tween(1100))
        }
    }

    val tint by animateColorAsState(
        when (state) {
            OrbState.SUCCESS -> colors.success
            OrbState.ERROR -> colors.error
            OrbState.LISTENING -> colors.secondary
            else -> colors.primary
        },
        animationSpec = tween(400), label = "orbTint",
    )
    val accent2 = colors.tertiary

    val particleCount = if (lowPower) 0 else (24 + 96 * intensity.coerceIn(0f, 1f)).toInt()
    val particles = remember(particleCount) {
        val rnd = Random(42)
        List(particleCount) {
            Particle(
                theta = rnd.nextFloat() * 2f * PI.toFloat(),
                phi = (rnd.nextFloat() - 0.5f) * PI.toFloat() * 0.9f,
                radius = 0.62f + rnd.nextFloat() * 0.5f,
                speed = 0.15f + rnd.nextFloat() * 0.45f,
                size = 1.2f + rnd.nextFloat() * 2.2f,
            )
        }
    }
    val level by rememberUpdatedState(micLevel)

    Canvas(modifier) {
        val t = time.floatValue
        val c = center
        val r = size.minDimension * 0.22f
        val breath = 1f + 0.035f * sin(t * 1.6f) + if (state == OrbState.LISTENING) level * 0.12f else 0f

        // Ambient glow
        drawCircle(
            Brush.radialGradient(
                listOf(tint.copy(alpha = 0.30f + 0.25f * flash.value), accent2.copy(alpha = 0.08f), Color.Transparent),
                center = c, radius = r * 3.0f,
            ),
            radius = r * 3.0f, center = c,
        )

        if (state == OrbState.LISTENING && !lowPower) drawListeningWaves(c, r, t, level, tint)
        if (flash.value > 0.01f) {
            drawCircle(tint.copy(alpha = flash.value * 0.8f), radius = r * (1.2f + (1 - flash.value) * 1.6f), center = c, style = Stroke(width = 3f + 6f * flash.value))
        }

        drawRings(c, r, t, tint, accent2, lowPower, state == OrbState.PROCESSING)
        if (!lowPower) drawParticles(particles, c, r, t, tint, accent2, state == OrbState.PROCESSING)
        drawCore(c, r * breath, t, tint, accent2, lowPower)
        if (state == OrbState.SPEAKING || speechPulse.value > 0.02f) drawSpeechWave(c, r * breath, t, speechPulse.value, tint)
    }
}

private fun DrawScope.drawCore(c: Offset, r: Float, t: Float, tint: Color, accent: Color, lowPower: Boolean) {
    // Shaded sphere: light from the upper left, dark rim.
    drawCircle(
        Brush.radialGradient(
            listOf(Color.White.copy(alpha = 0.95f), tint.copy(alpha = 0.95f), tint.copy(alpha = 0.55f), accent.copy(alpha = 0.35f), Color(0xFF020611)),
            center = Offset(c.x - r * 0.35f, c.y - r * 0.4f), radius = r * 1.45f,
        ),
        radius = r, center = c,
    )
    if (lowPower) return
    // Rotating meridians and latitude bands give the sphere depth.
    val sphere = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r)) }
    clipPath(sphere) {
        for (i in 0 until 6) {
            val phase = t * 0.6f + i * (PI.toFloat() / 6f)
            val w = abs(cos(phase)) * r
            val front = sin(phase) > 0
            drawOval(
                color = Color.White.copy(alpha = if (front) 0.22f else 0.07f),
                topLeft = Offset(c.x - w, c.y - r), size = Size(w * 2, r * 2),
                style = Stroke(width = 1.4f),
            )
        }
        for (j in 1..3) {
            val y = r * (j / 4f) * 1.6f - r * 0.8f
            val half = kotlin.math.sqrt((r * r - y * y).coerceAtLeast(0f))
            drawOval(Color.White.copy(alpha = 0.10f), Offset(c.x - half, c.y + y - half * 0.18f), Size(half * 2, half * 0.36f), style = Stroke(1.2f))
        }
        // Swirling energy
        rotate(t * 40f, c) {
            drawCircle(
                Brush.sweepGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.25f), Color.Transparent, tint.copy(alpha = 0.3f), Color.Transparent), c),
                radius = r, center = c, blendMode = BlendMode.Plus,
            )
        }
    }
    // Specular highlight
    drawCircle(
        Brush.radialGradient(listOf(Color.White.copy(alpha = 0.55f), Color.Transparent), center = Offset(c.x - r * 0.38f, c.y - r * 0.42f), radius = r * 0.45f),
        radius = r * 0.45f, center = Offset(c.x - r * 0.38f, c.y - r * 0.42f),
    )
}

private fun DrawScope.drawRings(c: Offset, r: Float, t: Float, tint: Color, accent: Color, lowPower: Boolean, processing: Boolean) {
    val specs = if (lowPower) listOf(Triple(1.45f, 12f, 0.5f)) else listOf(
        Triple(1.35f, 18f, 0.55f),
        Triple(1.62f, -11f, 0.4f),
        Triple(1.95f, 7f, 0.28f),
    )
    specs.forEachIndexed { i, (scale, degPerSec, alpha) ->
        val radius = r * scale
        val angle = t * degPerSec * (if (processing) 2.2f else 1f)
        val color = if (i == 1) accent else tint
        rotate(angle, c) {
            val segments = 3 + i * 2
            val sweep = 360f / segments
            for (s in 0 until segments) {
                drawArc(
                    color = color.copy(alpha = alpha),
                    startAngle = s * sweep, sweepAngle = sweep * (0.55f - i * 0.08f),
                    useCenter = false,
                    topLeft = Offset(c.x - radius, c.y - radius), size = Size(radius * 2, radius * 2),
                    style = Stroke(width = (3.5f - i).coerceAtLeast(1.2f), cap = StrokeCap.Round),
                )
            }
            // Tick marks on the outer ring
            if (i == 2) for (k in 0 until 60 step 2) {
                val a = k * 6f * (PI.toFloat() / 180f)
                val p1 = Offset(c.x + cos(a) * radius * 1.04f, c.y + sin(a) * radius * 1.04f)
                val p2 = Offset(c.x + cos(a) * radius * 1.09f, c.y + sin(a) * radius * 1.09f)
                drawLine(tint.copy(alpha = 0.22f), p1, p2, strokeWidth = 1.2f)
            }
        }
    }
}

private fun DrawScope.drawParticles(ps: List<Particle>, c: Offset, r: Float, t: Float, tint: Color, accent: Color, processing: Boolean) {
    val flow = if (processing) 2.5f else 1f
    for ((i, p) in ps.withIndex()) {
        val th = p.theta + t * p.speed * flow
        val ph = p.phi + sin(t * 0.3f + i) * 0.08f
        // Project a point on a tilted sphere shell.
        val x3 = cos(ph) * cos(th)
        val y3 = sin(ph)
        val z3 = cos(ph) * sin(th)
        val tilt = 0.45f
        val y = y3 * cos(tilt) - z3 * sin(tilt)
        val z = y3 * sin(tilt) + z3 * cos(tilt)
        val rr = r * (1.25f + p.radius) * (if (processing) 1f + 0.06f * sin(t * 3 + i) else 1f)
        val depth = (z + 1f) / 2f // 0 back .. 1 front
        val pos = Offset(c.x + x3 * rr, c.y + y * rr)
        drawCircle((if (i % 3 == 0) accent else tint).copy(alpha = 0.15f + 0.75f * depth), radius = p.size * (0.6f + depth), center = pos)
    }
}

private fun DrawScope.drawListeningWaves(c: Offset, r: Float, t: Float, level: Float, tint: Color) {
    for (k in 0 until 4) {
        val phase = ((t * 0.9f + k * 0.25f) % 1f)
        val radius = r * (1.1f + phase * (1.6f + level * 1.4f))
        drawCircle(tint.copy(alpha = (1f - phase) * (0.35f + level * 0.5f)), radius = radius, center = c, style = Stroke(width = 2f + level * 4f))
    }
}

private fun DrawScope.drawSpeechWave(c: Offset, r: Float, t: Float, pulse: Float, tint: Color) {
    val path = Path()
    val steps = 120
    val base = r * 1.12f
    for (s in 0..steps) {
        val a = s / steps.toFloat() * 2f * PI.toFloat()
        val amp = r * 0.16f * pulse * (0.6f + 0.4f * sin(a * 3f + t * 5f)) * sin(a * 9f + t * 9f)
        val rr = base + amp
        val p = Offset(c.x + cos(a) * rr, c.y + sin(a) * rr)
        if (s == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    path.close()
    drawPath(path, tint.copy(alpha = 0.85f), style = Stroke(width = 2.4f))
    drawPath(path, tint.copy(alpha = 0.25f), style = Stroke(width = 8f))
}
