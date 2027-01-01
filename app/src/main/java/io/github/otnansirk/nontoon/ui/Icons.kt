package io.github.otnansirk.nontoon.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Monochrome line icons (24x24 grid), tinted by the caller. No icon font, no material-icons dependency. */
object Icons {
    private fun icon(name: String, fill: Boolean = false, block: PathBuilder.() -> Unit) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                fill = if (fill) SolidColor(Color.White) else null,
                stroke = if (fill) null else SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = block
            )
        }.build()

    val Search = icon("search") {
        moveTo(10.5f, 4f); arcToRelative(6.5f, 6.5f, 0f, true, true, 0f, 13f); arcToRelative(6.5f, 6.5f, 0f, true, true, 0f, -13f)
        moveTo(15.5f, 15.5f); lineTo(20f, 20f)
    }
    val Back = icon("back") { moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f) }
    val Close = icon("close") { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) }
    /** Rounded triangle. */
    val Play = icon("play", fill = true) {
        moveTo(9.2f, 5.1f); lineTo(18.9f, 11.0f); quadTo(20.4f, 12f, 18.9f, 13.0f); lineTo(9.2f, 18.9f)
        quadTo(7.5f, 19.9f, 7.5f, 17.9f); verticalLineTo(6.1f); quadTo(7.5f, 4.1f, 9.2f, 5.1f); close()
    }
    val Headphones = icon("headphones") {
        moveTo(4f, 15f); verticalLineTo(12f); arcToRelative(8f, 8f, 0f, false, true, 16f, 0f); verticalLineTo(15f)
        moveTo(4f, 15f); horizontalLineTo(7f); verticalLineTo(20f); horizontalLineTo(5f)
        arcToRelative(1f, 1f, 0f, false, true, -1f, -1f); close()
        moveTo(20f, 15f); horizontalLineTo(17f); verticalLineTo(20f); horizontalLineTo(19f)
        arcToRelative(1f, 1f, 0f, false, false, 1f, -1f); close()
    }
    val History = icon("history") {
        moveTo(4f, 12f); arcToRelative(8f, 8f, 0f, true, false, 2.4f, -5.7f); moveTo(4f, 4f); verticalLineTo(8f); horizontalLineTo(8f)
        moveTo(12f, 8f); verticalLineTo(12f); lineTo(15f, 14f)
    }
    val Refresh = icon("refresh") {
        moveTo(20f, 12f); arcToRelative(8f, 8f, 0f, true, true, -2.4f, -5.7f); moveTo(20f, 4f); verticalLineTo(8f); horizontalLineTo(16f)
    }
    val ArrowUpLeft = icon("fill-query") { moveTo(17f, 17f); lineTo(7f, 7f); moveTo(7f, 14f); verticalLineTo(7f); horizontalLineTo(14f) }
    /** Two rounded bars. */
    val Pause = icon("pause", fill = true) {
        moveTo(8f, 5f); quadTo(10f, 5f, 10f, 7f); verticalLineTo(17f); quadTo(10f, 19f, 8f, 19f); quadTo(6f, 19f, 6f, 17f)
        verticalLineTo(7f); quadTo(6f, 5f, 8f, 5f); close()
        moveTo(16f, 5f); quadTo(18f, 5f, 18f, 7f); verticalLineTo(17f); quadTo(18f, 19f, 16f, 19f); quadTo(14f, 19f, 14f, 17f)
        verticalLineTo(7f); quadTo(14f, 5f, 16f, 5f); close()
    }
    val Replay10 = icon("back10") {
        moveTo(4f, 12f); arcToRelative(8f, 8f, 0f, true, false, 2.4f, -5.7f); moveTo(4f, 4f); verticalLineTo(8f); horizontalLineTo(8f)
    }
    val Forward10 = icon("fwd10") {
        moveTo(20f, 12f); arcToRelative(8f, 8f, 0f, true, true, -2.4f, -5.7f); moveTo(20f, 4f); verticalLineTo(8f); horizontalLineTo(16f)
    }
    val Fullscreen = icon("fullscreen") {
        moveTo(4f, 9f); verticalLineTo(4f); horizontalLineTo(9f); moveTo(15f, 4f); horizontalLineTo(20f); verticalLineTo(9f)
        moveTo(20f, 15f); verticalLineTo(20f); horizontalLineTo(15f); moveTo(9f, 20f); horizontalLineTo(4f); verticalLineTo(15f)
    }
    val FullscreenExit = icon("fullscreen-exit") {
        moveTo(9f, 4f); verticalLineTo(9f); horizontalLineTo(4f); moveTo(20f, 9f); horizontalLineTo(15f); verticalLineTo(4f)
        moveTo(15f, 20f); verticalLineTo(15f); horizontalLineTo(20f); moveTo(4f, 15f); horizontalLineTo(9f); verticalLineTo(20f)
    }
    val Video = icon("video") {
        moveTo(4f, 7f); horizontalLineTo(15f); verticalLineTo(17f); horizontalLineTo(4f); close()
        moveTo(15f, 10f); lineTo(20f, 7f); verticalLineTo(17f); lineTo(15f, 14f)
    }
    val Settings = icon("settings") {
        // sliders: three lines with knobs
        moveTo(4f, 7f); horizontalLineTo(20f); moveTo(4f, 12f); horizontalLineTo(20f); moveTo(4f, 17f); horizontalLineTo(20f)
        moveTo(9f, 5f); verticalLineTo(9f); moveTo(15f, 10f); verticalLineTo(14f); moveTo(7f, 15f); verticalLineTo(19f)
    }
    val Download = icon("download") {
        moveTo(12f, 4f); verticalLineTo(15f); moveTo(7f, 10f); lineTo(12f, 15f); lineTo(17f, 10f)
        moveTo(5f, 19f); horizontalLineTo(19f)
    }
    /** Lines with a plus: save to a playlist */
    val SavePlaylist = icon("save-playlist") {
        moveTo(4f, 6f); horizontalLineTo(16f); moveTo(4f, 11f); horizontalLineTo(16f); moveTo(4f, 16f); horizontalLineTo(11f)
        moveTo(18f, 13f); verticalLineTo(21f); moveTo(14f, 17f); horizontalLineTo(22f)
    }
    /** Lines with a tick: saved */
    val Saved = icon("saved") {
        moveTo(4f, 6f); horizontalLineTo(16f); moveTo(4f, 11f); horizontalLineTo(16f); moveTo(4f, 16f); horizontalLineTo(10f)
        moveTo(13f, 17f); lineTo(16f, 20f); lineTo(21f, 14f)
    }
    val Check = icon("check") { moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 7f) }
    /** Library: stacked lines with a play mark (history + playlists) */
    val Library = icon("library") {
        moveTo(4f, 6f); horizontalLineTo(20f); moveTo(4f, 11f); horizontalLineTo(13f); moveTo(4f, 16f); horizontalLineTo(11f)
        moveTo(16f, 12.5f); lineTo(21f, 15.5f); lineTo(16f, 18.5f); close()
    }
    /** Gear: opens Settings from the You page */
    val Gear = icon("gear") {
        val teeth = 8
        val step = 2 * Math.PI / teeth
        fun pt(r: Double, a: Double) = Pair((12 + r * kotlin.math.cos(a)).toFloat(), (12 + r * kotlin.math.sin(a)).toFloat())
        for (i in 0 until teeth) {
            val a = i * step
            val p = listOf(pt(6.6, a - step * 0.30), pt(9.2, a - step * 0.16), pt(9.2, a + step * 0.16), pt(6.6, a + step * 0.30))
            if (i == 0) moveTo(p[0].first, p[0].second) else lineTo(p[0].first, p[0].second)
            p.drop(1).forEach { lineTo(it.first, it.second) }
        }
        close()
        moveTo(12f, 9f); arcToRelative(3f, 3f, 0f, true, true, 0f, 6f); arcToRelative(3f, 3f, 0f, true, true, 0f, -6f)
    }
    /** Vertical dots: row menu */
    val More = icon("more") {
        moveTo(12f, 5f); lineTo(12f, 5.01f); moveTo(12f, 12f); lineTo(12f, 12.01f); moveTo(12f, 19f); lineTo(12f, 19.01f)
    }
    val Pencil = icon("pencil") {
        moveTo(4f, 20f); lineTo(4.8f, 16.2f); lineTo(15.5f, 5.5f); lineTo(18.5f, 8.5f); lineTo(7.8f, 19.2f); close()
        moveTo(13.5f, 7.5f); lineTo(16.5f, 10.5f)
    }
    val Trash = icon("trash") {
        moveTo(4f, 7f); horizontalLineTo(20f); moveTo(9f, 7f); verticalLineTo(4.5f); horizontalLineTo(15f); verticalLineTo(7f)
        moveTo(6.5f, 7f); lineTo(7.5f, 20f); horizontalLineTo(16.5f); lineTo(17.5f, 7f)
        moveTo(10.5f, 11f); verticalLineTo(16f); moveTo(13.5f, 11f); verticalLineTo(16f)
    }
    val Shuffle = icon("shuffle") {
        moveTo(3f, 7f); horizontalLineTo(7f); lineTo(16f, 17f); horizontalLineTo(20f)
        moveTo(3f, 17f); horizontalLineTo(7f); lineTo(9.6f, 14.1f)
        moveTo(13.4f, 9.9f); lineTo(16f, 7f); horizontalLineTo(20f)
        moveTo(17.5f, 4.5f); lineTo(20f, 7f); lineTo(17.5f, 9.5f)
        moveTo(17.5f, 14.5f); lineTo(20f, 17f); lineTo(17.5f, 19.5f)
    }
    val SkipNext = icon("skip-next") { moveTo(6f, 6f); lineTo(14f, 12f); lineTo(6f, 18f); close(); moveTo(18f, 6f); verticalLineTo(18f) }
    val SkipPrevious = icon("skip-previous") { moveTo(18f, 6f); lineTo(10f, 12f); lineTo(18f, 18f); close(); moveTo(6f, 6f); verticalLineTo(18f) }
    /** Captions: a screen with two "C" marks. */
    val Captions = icon("captions") {
        moveTo(5f, 5f); horizontalLineTo(19f); arcToRelative(2f, 2f, 0f, false, true, 2f, 2f); verticalLineTo(17f)
        arcToRelative(2f, 2f, 0f, false, true, -2f, 2f); horizontalLineTo(5f); arcToRelative(2f, 2f, 0f, false, true, -2f, -2f)
        verticalLineTo(7f); arcToRelative(2f, 2f, 0f, false, true, 2f, -2f); close()
        moveTo(10.5f, 10.2f); arcToRelative(2.2f, 2.2f, 0f, true, false, 0f, 3.6f)
        moveTo(17f, 10.2f); arcToRelative(2.2f, 2.2f, 0f, true, false, 0f, 3.6f)
    }
    val Plus = icon("plus") { moveTo(12f, 5f); verticalLineTo(19f); moveTo(5f, 12f); horizontalLineTo(19f) }
    val ChevronRight = icon("chevron-right") { moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f) }
    val ChevronUp = icon("chevron-up") { moveTo(5f, 15f); lineTo(12f, 8f); lineTo(19f, 15f) }
    val ChevronDown = icon("chevron-down") { moveTo(5f, 9f); lineTo(12f, 16f); lineTo(19f, 9f) }
    val Mic = icon("mic") {
        moveTo(12f, 3f); arcToRelative(3f, 3f, 0f, false, false, -3f, 3f); verticalLineTo(12f)
        arcToRelative(3f, 3f, 0f, false, false, 6f, 0f); verticalLineTo(6f); arcToRelative(3f, 3f, 0f, false, false, -3f, -3f); close()
        moveTo(5.5f, 11f); arcToRelative(6.5f, 6.5f, 0f, false, false, 13f, 0f)
        moveTo(12f, 17.5f); verticalLineTo(21f)
    }
}
