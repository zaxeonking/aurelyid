package com.musicverse.app.splash

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.util.lerp
import com.musicverse.app.designsystem.bloubCloud
import com.musicverse.app.designsystem.bloubEyes
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Pembuka splash ala lampu Pixar, dengan Bloub: melompat masuk dari kanan (tiga lompatan makin kecil, gepeng saat
 * mendarat) -> berdiri bingung (mata celingak-celinguk, kepala miring, tanda tanya) -> meluncur ke ATAS keluar layar ->
 * logo merek terbentuk -> Bloub jatuh dari atas dan mendarat di atas logo (memantul dua kali, lalu duduk di sana
 * sampai penutup).
 *
 * Angka waktu (ms, jam `clock` splash) semua tebakan dari video referensi; sesuaikan di perangkat.
 */
internal object BloubIntro {
    const val HOP_MS = 850f
    const val CONFUSED_MS = 800f
    const val LAUNCH_MS = 500f

    /** Bloub sudah di luar layar (atas) sampai [FALL_START_MS]. */
    const val GONE_MS = HOP_MS + CONFUSED_MS + LAUNCH_MS

    /** Jatuh dimulai setelah logo terisi penuh (ComboSpec.LOGO_START_MS + FILL_START_MS + FILL_MS ~ 3370 - sedikit tumpang tindih). */
    const val FALL_START_MS = 3000f
    const val FALL_MS = 450f
    const val LAND_MS = FALL_START_MS + FALL_MS

    private val HOP_START = floatArrayOf(0f, 300f, 560f)
    private val HOP_DUR = floatArrayOf(300f, 260f, 290f)

    // Tinggi lompatan sebagai pecahan ukuran badan.
    private val HOP_H = floatArrayOf(0.95f, 0.6f, 0.35f)

    private fun easeOutBack(x: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        val p = x - 1f
        return 1f + c3 * p * p * p + c1 * p * p
    }

    private fun seg(c: Float, from: Float, to: Float): Float = ((c - from) / (to - from)).coerceIn(0f, 1f)

    /**
     * Gambar Bloub pada jam [t] (ms). [bodyPx] = lebar badan. [restX]/[restGround] = titik duduk di atas logo (pusat x,
     * tepi atas logo); bila tidak diketahui (NaN) fase jatuh dilewati. Tidak menggambar saat di luar layar.
     */
    fun draw(
        scope: DrawScope,
        t: Float,
        ink: Color,
        bg: Color,
        bodyPx: Float,
        restX: Float,
        restGround: Float,
    ) = with(scope) {
        if (t < 0f || (t in GONE_MS..FALL_START_MS)) return@with
        if (t >= FALL_START_MS && (restX.isNaN() || restGround.isNaN())) return@with
        val w = size.width
        val h = size.height
        val cx0 = w / 2f
        var groundY = h / 2f + bodyPx * 0.5f // dasar badan saat berdiri

        var x = cx0
        var lift = 0f // naik (px, positif = ke atas)
        var sx = 1f
        var sy = 1f
        var rot = 0f
        var look = 0f // -1 kiri .. 1 kanan
        var open = 1f
        var question = 0f
        var shadow = 1f

        when {
            t < BloubIntro.HOP_MS -> {
                val xStart = w + bodyPx * 0.7f
                val xs = floatArrayOf(xStart, xStart - (xStart - cx0) * 0.45f, xStart - (xStart - cx0) * 0.78f, cx0)
                var i = 0
                while (i < 2 && t >= HOP_START[i + 1]) i++
                val u = ((t - HOP_START[i]) / HOP_DUR[i]).coerceIn(0f, 1f)
                x = lerp(xs[i], xs[i + 1], u)
                lift = HOP_H[i] * bodyPx * 4f * u * (1f - u)
                val stretch = sin(PI.toFloat() * u)
                val squash = max(0f, (0.14f - u) / 0.14f) + max(0f, (u - 0.86f) / 0.14f)
                sy = 1f + 0.16f * stretch - 0.22f * squash
                sx = 1f - 0.10f * stretch + 0.14f * squash
                rot = -10f * sin(2f * PI.toFloat() * u)
                look = -1f
                shadow = 1f - (lift / (bodyPx * 1.2f)).coerceIn(0f, 0.7f)
            }
            t < BloubIntro.HOP_MS + CONFUSED_MS -> {
                val c = t - BloubIntro.HOP_MS
                // Sisa pegas pendaratan.
                val settle = (1f - seg(c, 0f, 140f))
                sy = 1f - 0.12f * settle
                sx = 1f + 0.08f * settle
                look =
                    when {
                        c < 180f -> -1f
                        c < 420f -> lerp(-1f, 1f, seg(c, 180f, 420f))
                        c < 600f -> lerp(1f, -0.6f, seg(c, 420f, 600f))
                        else -> lerp(-0.6f, 0f, seg(c, 600f, 800f))
                    }
                rot = -8f * look
                question = easeOutBack(seg(c, 250f, 500f)) * (1f - seg(c, 700f, 800f))
                if (c in 640f..720f) open = 1f - 0.9f * sin(PI.toFloat() * (c - 640f) / 80f)
            }
            t < GONE_MS -> {
                val s = (t - BloubIntro.HOP_MS - CONFUSED_MS) / LAUNCH_MS
                // Jongkok sebentar (antisipasi), lalu meluncur ke ATAS makin cepat sambil memanjang.
                val crouch = seg(s, 0f, 0.22f)
                val p = seg(s, 0.22f, 1f)
                val travel = groundY + bodyPx * 0.3f
                lift = p * p * travel
                sy = lerp(1f, 0.78f, crouch) + 0.7f * p
                sx = 1f / kotlin.math.sqrt(sy)
                rot = 5f * sin(p * PI.toFloat() * 3f) * (1f - p)
                shadow = 1f - p
                look = 0f
            }
            t < LAND_MS -> {
                // Jatuh dari atas layar ke tepi atas logo, makin cepat (gravitasi) sambil memanjang.
                val u = ((t - FALL_START_MS) / FALL_MS).coerceIn(0f, 1f)
                x = restX
                val startBottom = -bodyPx * 0.3f
                val bottom = startBottom + (restGround - startBottom) * u * u
                groundY = bottom
                sy = 1f + 0.5f * u
                sx = 1f / kotlin.math.sqrt(sy)
                shadow = 0f
            }
            else -> {
                // Mendarat: pantul 0,28 tinggi badan (300 ms), pantul kecil (220 ms), lalu duduk bernapas + kedip.
                x = restX
                groundY = restGround
                shadow = 0f
                val c = t - LAND_MS
                when {
                    c < 300f -> {
                        val u = c / 300f
                        lift = 0.28f * bodyPx * 4f * u * (1f - u)
                        val squash = max(0f, (0.18f - u) / 0.18f) + max(0f, (u - 0.82f) / 0.18f)
                        sy = 1f + 0.12f * sin(PI.toFloat() * u) - 0.3f * squash
                        sx = 1f - 0.07f * sin(PI.toFloat() * u) + 0.2f * squash
                    }
                    c < 520f -> {
                        val u = (c - 300f) / 220f
                        lift = 0.1f * bodyPx * 4f * u * (1f - u)
                        val squash = max(0f, (0.2f - u) / 0.2f) + max(0f, (u - 0.8f) / 0.2f)
                        sy = 1f - 0.14f * squash
                        sx = 1f + 0.09f * squash
                    }
                    else -> {
                        val r = c - 520f
                        val breath = sin(r / 700f * 2f * PI.toFloat())
                        sy = 1f + 0.02f * breath
                        sx = 1f - 0.014f * breath
                        look = 0f
                        // Kedip sekali setelah ~0,5 dtk.
                        if (r in 500f..580f) open = 1f - 0.9f * sin(PI.toFloat() * (r - 500f) / 80f)
                    }
                }
            }
        }

        // Bayangan alas (hanya selama di lantai / melompat).
        if (shadow > 0.01f) {
            val sw = bodyPx * 0.78f * shadow
            drawOval(
                ink.copy(alpha = 0.12f * shadow),
                topLeft = Offset(x - sw / 2f, groundY - bodyPx * 0.02f),
                size = Size(sw, bodyPx * 0.09f * shadow),
            )
        }

        val left = x - bodyPx / 2f
        val top = groundY - bodyPx - lift
        withTransform({
            translate(left, top)
            scale(sx, sy, Offset(bodyPx / 2f, bodyPx * 0.95f))
            rotate(rot, Offset(bodyPx / 2f, bodyPx * 0.9f))
        }) {
            bloubCloud(bodyPx, ink)
            bloubEyes(
                s = bodyPx, cx = 0.5f, cy = 0.5f, w = 0.12f, h = 0.27f, gap = 0.145f,
                tilt = 14f, open = open, color = bg, look = look * 0.035f * bodyPx,
            )
        }

        if (question > 0.01f) {
            // Tanda tanya di kanan-atas kepala: busur + batang + titik.
            val r = 0.085f * bodyPx * question
            val qx = x + 0.40f * bodyPx
            val qy = top - 0.10f * bodyPx
            val stroke = 0.05f * bodyPx * question
            drawArc(
                color = ink,
                startAngle = -200f,
                sweepAngle = 250f,
                useCenter = false,
                topLeft = Offset(qx - r, qy - r),
                size = Size(2f * r, 2f * r),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            val ang = 50f * PI.toFloat() / 180f
            drawLine(
                ink,
                Offset(qx + r * cos(ang), qy + r * sin(ang)),
                Offset(qx, qy + r * 1.75f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            drawCircle(ink, stroke * 0.75f, Offset(qx, qy + r * 2.7f))
        }
    }
}
