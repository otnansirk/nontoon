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
    val Play = icon("play", fill = true) { moveTo(8f, 5f); lineTo(19f, 12f); lineTo(8f, 19f); close() }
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
    val Pause = icon("pause", fill = true) {
        moveTo(7f, 5f); horizontalLineTo(10f); verticalLineTo(19f); horizontalLineTo(7f); close()
        moveTo(14f, 5f); horizontalLineTo(17f); verticalLineTo(19f); horizontalLineTo(14f); close()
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
    val Plus = icon("plus") { moveTo(12f, 5f); verticalLineTo(19f); moveTo(5f, 12f); horizontalLineTo(19f) }
    val ChevronRight = icon("chevron-right") { moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f) }
    val Mic = icon("mic") {
        moveTo(12f, 3f); arcToRelative(3f, 3f, 0f, false, false, -3f, 3f); verticalLineTo(12f)
        arcToRelative(3f, 3f, 0f, false, false, 6f, 0f); verticalLineTo(6f); arcToRelative(3f, 3f, 0f, false, false, -3f, -3f); close()
        moveTo(5.5f, 11f); arcToRelative(6.5f, 6.5f, 0f, false, false, 13f, 0f)
        moveTo(12f, 17.5f); verticalLineTo(21f)
    }
}
