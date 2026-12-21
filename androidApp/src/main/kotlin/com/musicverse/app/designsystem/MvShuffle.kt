package com.musicverse.app.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.musicverse.app.R
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * Animasi ikon Acak (Shuffle). Satu ikon, dua pemakai, SATU sumber status (status acak pemutar, bukan salinan):
 *  - [MvShuffleGlyph]: ikon saja (tanpa latar). Dipakai kontrol pemutar penuh lewat `MvToggleControl(animatedShuffle = true)`.
 *  - [MvShuffleRoundAction]: tombol bulat di halaman playlist (ukuran/letak sama dengan `MvRoundAction` biasa).
 *
 * Bentuk ikon sama persis dengan `PlayerIcons.Shuffle` (24x24, garis 2): dua jalur silang. Jalur turun (kiri-atas ke
 * kanan-bawah) dan jalur naik (kiri-bawah ke kanan-atas, terputus di titik silang). Animasi menggambar ulang jalur
 * sepanjang arah panahnya (stroke/path-drawing) dengan PathMeasure; tidak ada tata letak ulang, tidak ada animasi yang
 * berjalan terus: semuanya berhenti sendiri.
 */

private const val SHUFFLE_DOWN = "M3 7 H6 C12 7 12 17 18 17 H21"
private const val SHUFFLE_DOWN_HEAD = "M18 14 L21 17 L18 20"
private const val SHUFFLE_UP_A = "M3 17 H6 C8 17 9 16 10 14.5"
private const val SHUFFLE_UP_B = "M14 9.5 C15 8 16 7 18 7 H21"
private const val SHUFFLE_UP_HEAD = "M18 4 L21 7 L18 10"

/** Satu jalur panah: potongan garis (diukur berurutan) + kepala panah. */
private class ShuffleLane(parts: List<String>, head: String) {
    val parts: List<Path> = parts.map { PathParser().parsePathString(it).toPath() }
    val head: Path = PathParser().parsePathString(head).toPath()
    val measures: List<PathMeasure> = this.parts.map { p -> PathMeasure().also { it.setPath(p, false) } }
    val lengths: List<Float> = measures.map { it.length }
    val total: Float = lengths.sum()
}

private class ShuffleGeometry {
    val lanes = listOf(ShuffleLane(listOf(SHUFFLE_DOWN), SHUFFLE_DOWN_HEAD), ShuffleLane(listOf(SHUFFLE_UP_A, SHUFFLE_UP_B), SHUFFLE_UP_HEAD))
    val scratch = Path()
}

/** Menggambar bagian jalur dari pecahan [from] sampai [to] (0..1 sepanjang jalur, searah panah). */
private fun DrawScope.strokeRange(
    lane: ShuffleLane,
    scratch: Path,
    from: Float,
    to: Float,
    color: Color,
    width: Float,
    alpha: Float,
) {
    if (alpha <= 0f || to <= from) return
    val start = from * lane.total
    val end = to * lane.total
    var offset = 0f
    for (i in lane.parts.indices) {
        val len = lane.lengths[i]
        val s = max(start - offset, 0f)
        val e = min(end - offset, len)
        if (e > s) {
            scratch.rewind()
            lane.measures[i].getSegment(s, e, scratch, true)
            drawPath(scratch, color, alpha = alpha, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        offset += len
    }
}

private fun DrawScope.strokeHead(
    lane: ShuffleLane,
    color: Color,
    width: Float,
    alpha: Float,
) {
    if (alpha <= 0f) return
    drawPath(lane.head, color, alpha = alpha, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/**
 * Ikon Acak beranimasi, tanpa latar.
 *  - [active] berganti: jalur digambar ulang dari kiri ke kanan dengan warna aktif ([activeColor]) di atas ikon [idleColor]
 *    (kepala panah menyusul di ujung), lalu cahaya tipis menyala. Dinonaktifkan = urutan sebaliknya, kembali ke [idleColor].
 *  - [pulseTick] naik: satu sapuan cahaya meluncur sepanjang kedua jalur (dipakai tombol di playlist; tidak mengubah status).
 * Ukuran = [size] persegi; tidak mengubah tata letak. Kurangi gerakan = langsung ganti, tanpa gerak.
 */
@Composable
fun MvShuffleGlyph(
    active: Boolean,
    activeColor: Color,
    idleColor: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    pulseTick: Int = 0,
) {
    val geo = remember { ShuffleGeometry() }
    // Mulai dari keadaan sebenarnya (tanpa animasi saat pertama tampil / kembali ke layar).
    val fill = remember { Animatable(if (active) 1f else 0f) }
    val pulse = remember { Animatable(0f) }
    val motion = MvTheme.motion
    val duration = motion.ms(300)
    LaunchedEffect(active) {
        val target = if (active) 1f else 0f
        if (duration == 0) fill.snapTo(target) else fill.animateTo(target, tween(duration, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(pulseTick) {
        if (pulseTick == 0 || duration == 0) return@LaunchedEffect
        pulse.snapTo(0f)
        pulse.animateTo(1f, tween(duration + 20, easing = FastOutSlowInEasing))
        pulse.snapTo(0f)
    }
    Canvas(modifier.size(size)) {
        val unit = this.size.width / 24f
        scale(unit, unit, pivot = Offset.Zero) {
            val f = fill.value
            val p = pulse.value
            // Dasar: ikon penuh. Warnanya baru ikut berganti di ujung animasi supaya tepi anti-alias tidak menyisakan garis putih.
            val base = lerp(idleColor, activeColor, ((f - 0.85f) / 0.15f).coerceIn(0f, 1f))
            for (lane in geo.lanes) {
                strokeRange(lane, geo.scratch, 0f, 1f, base, 2f, 1f)
                strokeHead(lane, base, 2f, 1f)
            }
            if (f > 0f && f < 1f) {
                // Lapisan gambar-ulang: warna aktif tumbuh sepanjang jalur; kepala panah muncul di 75%..100%.
                val headAlpha = ((f - 0.75f) / 0.25f).coerceIn(0f, 1f)
                for (lane in geo.lanes) {
                    strokeRange(lane, geo.scratch, 0f, f, activeColor, 2f, 1f)
                    strokeHead(lane, activeColor, 2f, headAlpha)
                }
            }
            if (f > 0f) {
                // Cahaya hijau tipis (aktif): dua lapis garis lebih lebar dan transparan, ikut tumbuh bersama jalur.
                val headAlpha = ((f - 0.75f) / 0.25f).coerceIn(0f, 1f)
                for (lane in geo.lanes) {
                    strokeRange(lane, geo.scratch, 0f, f, activeColor, 6f, 0.10f * f)
                    strokeRange(lane, geo.scratch, 0f, f, activeColor, 4f, 0.16f * f)
                    strokeHead(lane, activeColor, 6f, 0.10f * f * headAlpha)
                    strokeHead(lane, activeColor, 4f, 0.16f * f * headAlpha)
                }
            }
            if (p > 0f && p < 1f) {
                // Sapuan cahaya: jendela selebar 50% jalur meluncur dari pangkal ke kepala panah, memudar di ujungnya.
                val window = 0.5f
                val end = p * (1f + window)
                val from = (end - window).coerceAtLeast(0f)
                val to = end.coerceAtMost(1f)
                val env = sin(PI.toFloat() * p).coerceIn(0f, 1f)
                val color = lerp(activeColor, idleColor, f)
                val headAlpha = ((end - 0.85f) / 0.15f).coerceIn(0f, 1f) * env
                for (lane in geo.lanes) {
                    strokeRange(lane, geo.scratch, from, to, color, 2f, env)
                    strokeHead(lane, color, 2f, headAlpha)
                }
            }
        }
    }
}

/**
 * Tombol Acak bulat untuk halaman playlist. Ukuran, bentuk, warna latar, dan letak SAMA dengan `MvRoundAction` biasa
 * (target sentuh `dims.touch`, latar `raised`); yang ditambah hanya gerak:
 *  - tekan: mengecil ke 0,92 lalu kembali ke 1,0 (`mvPressScale`, sudah ada);
 *  - ketuk: riak melingkar dari pusat (350 ms) + sapuan jalur pada ikon;
 *  - [active] (status acak pemutar): ikon putih -> hijau aksen dengan cahaya lembut di dalam tombol; mati = kembali memudar ke putih.
 * Ketukan beruntun aman: tiap ketukan memulai ulang riak dan sapuan.
 */
@Composable
fun MvShuffleRoundAction(
    active: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val c = MvTheme.colors
    val motion = MvTheme.motion
    val source = remember { MutableInteractionSource() }
    val shape = MvTheme.shapes.control
    val size = MvTheme.dims.touch
    var tick by remember { mutableIntStateOf(0) }
    val ripple = remember { Animatable(0f) }
    val glow by mvAnimatedFloat(if (active) 1f else 0f, "shuffle-glow", durationMs = 300)
    val rippleMs = motion.ms(350)
    LaunchedEffect(tick) {
        if (tick == 0 || rippleMs == 0) return@LaunchedEffect
        ripple.snapTo(0f)
        ripple.animateTo(1f, tween(rippleMs, easing = FastOutSlowInEasing))
        ripple.snapTo(0f)
    }
    val stateText = stringResource(if (active) R.string.player_state_on else R.string.player_state_off)
    Box(
        modifier =
            modifier
                .alpha(mvAnimatedFloat(if (enabled) 1f else 0.4f).value)
                .mvPressScale(source, pressedScale = 0.92f)
                .size(size)
                .clip(shape)
                .background(c.raised, shape)
                .drawBehind {
                    val center = Offset(this.size.width / 2f, this.size.height / 2f)
                    val radius = this.size.minDimension / 2f
                    if (glow > 0f) {
                        drawCircle(
                            brush = Brush.radialGradient(listOf(c.accent.copy(alpha = 0.22f * glow), Color.Transparent), center, radius),
                            radius = radius,
                            center = center,
                        )
                    }
                    val r = ripple.value
                    if (r > 0f && r < 1f) {
                        drawCircle(
                            color = (if (active) c.accent else c.ink).copy(alpha = 0.26f * (1f - r)),
                            radius = radius * r,
                            center = center,
                        )
                    }
                }
                .mvFocusRing(source, shape)
                .mvClickable(source, enabled) {
                    tick++
                    onClick()
                }
                .semantics {
                    this.contentDescription = contentDescription
                    stateDescription = stateText
                },
        contentAlignment = Alignment.Center,
    ) {
        MvShuffleGlyph(active = active, activeColor = c.accent, idleColor = c.ink, size = MvTheme.dims.icon, pulseTick = tick)
    }
}
