package app.pageos.ui.reader.aa

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/** Sun with 8 rays on the 24-unit, 1.7-stroke grid of ui/icons/PageOsIcons. */
private fun sun(name: String, core: Float, rayFrom: Float, rayTo: Float): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).path(
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 1.7f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ) {
        moveTo(12f + core, 12f)
        arcTo(core, core, 0f, true, true, 12f - core, 12f)
        arcTo(core, core, 0f, true, true, 12f + core, 12f)
        repeat(8) { i ->
            val a = i * Math.PI / 4
            moveTo(12f + rayFrom * cos(a).toFloat(), 12f + rayFrom * sin(a).toFloat())
            lineTo(12f + rayTo * cos(a).toFloat(), 12f + rayTo * sin(a).toFloat())
        }
    }.build()

internal val SunSmall: ImageVector = sun("sun-small", core = 3f, rayFrom = 6f, rayTo = 7.5f)
internal val SunLarge: ImageVector = sun("sun-large", core = 4f, rayFrom = 7f, rayTo = 9.5f)
