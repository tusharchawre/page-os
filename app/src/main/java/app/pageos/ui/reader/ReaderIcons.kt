package app.pageos.ui.reader

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Reader icons on the same grid and stroke as ui/icons/PageOsIcons. Tint via Icon(tint). */
internal object ReaderIcons {
    private fun icon(name: String, filled: Boolean = false, block: PathBuilder.() -> Unit) =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).path(
            fill = if (filled) SolidColor(Color.Black) else null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.7f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block,
        ).build()

    val Back = icon("back") { moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f) }

    val Close = icon("close") {
        moveTo(6f, 6f); lineTo(18f, 18f)
        moveTo(18f, 6f); lineTo(6f, 18f)
    }

    val Contents = icon("contents") {
        moveTo(4f, 7f); lineTo(20f, 7f)
        moveTo(4f, 12f); lineTo(20f, 12f)
        moveTo(4f, 17f); lineTo(14f, 17f)
    }

    val Pen = icon("pen") {
        moveTo(15.5f, 4.5f); lineTo(19.5f, 8.5f); lineTo(9f, 19f); lineTo(5f, 19f); lineTo(5f, 15f); close()
        moveTo(13f, 7f); lineTo(17f, 11f)
    }

    private val bookmarkPath: PathBuilder.() -> Unit = {
        moveTo(6.5f, 4f); lineTo(17.5f, 4f); lineTo(17.5f, 20f); lineTo(12f, 16f); lineTo(6.5f, 20f); close()
    }
    val Bookmark = icon("bookmark", block = bookmarkPath)
    val BookmarkFilled = icon("bookmark-filled", filled = true, block = bookmarkPath)
}
