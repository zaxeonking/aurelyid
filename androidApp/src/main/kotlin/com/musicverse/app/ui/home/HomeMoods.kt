package com.musicverse.app.ui.home

import com.musicverse.app.designsystem.mvIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.ui.image.drawMoodMotif
import com.musicverse.app.ui.image.toComposeColor
import com.musicverse.shared.home.MOOD_GRID_COLUMNS
import com.musicverse.shared.home.MOOD_GRID_ROWS
import com.musicverse.shared.home.TasteProfile
import com.musicverse.shared.home.personalizedHomeMoods
import com.musicverse.shared.home.placeMoodGrid
import com.musicverse.shared.navigation.AppRoute
import com.musicverse.shared.navigation.SearchView
import kotlinx.coroutines.delay

private val MoodGap = 10.dp
private const val HOUR_CHECK_MS = 60_000L

private fun currentHourOfDay(): Int = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)

private val MoodRowHeight = 84.dp // 5,25rem
private val MoodArtMax = 136.dp // `max-h-[8.5rem]`

/**
 * "Pilih suasanamu" (legacy `HomeMood.tsx`): grid 6 kolom x 3 baris tinggi 84 dp, jarak 10 dp; lebar kotak 4/2/2/2/2
 * dan satu kotak tinggi, ditempatkan oleh `placeMoodGrid` (aliran baris CSS). Ketuk = buka daftar lagu suasana itu di
 * tab Jelajah (`AppRoute.Search(Mood, id)`), jalur yang sama dengan kotak suasana di sana.
 *
 * Kotak masuk bergantian (`mv-in`, ~70 ms per kotak). Belum: varian `sm:` (baris 6,5rem).
 */
@Composable
fun HomeMoods(
    onNavigate: (AppRoute) -> Unit,
    gutter: Dp,
    modifier: Modifier = Modifier,
    taste: TasteProfile = TasteProfile.EMPTY,
) {
    // Suasana mengikuti jam dan selera. Jam diperiksa tiap menit (murah) sehingga kotak ikut berganti saat jam
    // berubah walau Beranda dibiarkan terbuka, dan menyusul bila perangkat sempat tidur melewati pergantian jam.
    var hour by remember { mutableIntStateOf(currentHourOfDay()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(HOUR_CHECK_MS)
            val now = currentHourOfDay()
            if (now != hour) hour = now
        }
    }
    val cells = remember(taste, hour) { placeMoodGrid(personalizedHomeMoods(taste, hour)) }
    Column(modifier.fillMaxWidth()) {
        HomeSectionTitle(
            title = stringResource(R.string.home_moods_title),
            subtitle = stringResource(R.string.home_moods_subtitle),
        )
        BoxWithConstraints(Modifier.fillMaxWidth().height(MoodRowHeight * MOOD_GRID_ROWS + MoodGap * (MOOD_GRID_ROWS - 1))) {
            val unit = (maxWidth - MoodGap * (MOOD_GRID_COLUMNS - 1)) / MOOD_GRID_COLUMNS
            for ((n, cell) in cells.withIndex()) {
                val width = unit * cell.columnSpan + MoodGap * (cell.columnSpan - 1)
                val height = MoodRowHeight * cell.rowSpan + MoodGap * (cell.rowSpan - 1)
                val mood = cell.mood
                MvMoodTile(
                    title = mood.label,
                    subtitle = mood.hint,
                    startColor = mood.from.toComposeColor(),
                    endColor = mood.to.toComposeColor(),
                    onClick = { onNavigate(AppRoute.Search(SearchView.Mood, mood.id)) },
                    modifier =
                        Modifier
                            .offset(x = (unit + MoodGap) * cell.column, y = (MoodRowHeight + MoodGap) * cell.row)
                            .size(width, height)
                            .mvIn(n * 2),
                    height = null,
                    art = {
                        val side = minOf(height, MoodArtMax)
                        Canvas(Modifier.size(side)) { drawMoodMotif(mood.shape) }
                    },
                )
            }
        }
    }
}
