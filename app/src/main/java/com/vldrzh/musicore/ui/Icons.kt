package com.vldrzh.musicore.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The prototype's line icons, on a 24 by 24 grid. */
object Icons {
    private const val SPARK = "M9.937 15.5A2 2 0 0 0 8.5 14.063l-6.135-1.582a.5.5 0 0 1 0-.962L8.5 9.936A2 2 0 0 0 9.937 8.5l1.582-6.135a.5.5 0 0 1 .963 0L14.063 8.5A2 2 0 0 0 15.5 9.937l6.135 1.581a.5.5 0 0 1 0 .964L15.5 14.063a2 2 0 0 0-1.437 1.437l-1.582 6.135a.5.5 0 0 1-.963 0z"
    private const val HEART = "M19 14c1.49-1.46 3-3.21 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.76 0-3 .5-4.5 2-1.5-1.5-2.74-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4.05 3 5.5l7 7Z"

    val Assistant = line("$SPARK M20 3v4 M22 5h-4 M4 17v2 M5 18H3")
    val Spark = line(SPARK)
    val Library = line("m16 6 4 14 M12 6v14 M8 8v12 M4 4v16")
    val Heart = line(HEART)
    val HeartFilled = line(HEART, filled = true)
    val History = line("M12 6v6l4 2 M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20z")
    val Settings = line("M4 21v-7 M4 10V3 M12 21v-9 M12 8V3 M20 21v-5 M20 12V3 M1 14h6 M9 8h6 M17 16h6")
    val Send = line("m22 2-7 20-4-9-9-4Z M22 2 11 13")
    val Check = line("M20 6 9 17l-5-5", width = 2.2f)
    val Close = line("M18 6 6 18 M6 6l12 12")
    val Plus = line("M12 5v14 M5 12h14", width = 2.2f)
    val Back = line("m15 18-6-6 6-6")
    val Forward = line("m9 18 6-6-6-6")
    val ChevronDown = line("m6 9 6 6 6-6")
    val Import = line("M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4 M7 10l5 5 5-5 M12 15V3")
    val File = line("M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z M14 2v6h6")
    val Search = line("m21 21-4.3-4.3 M11 19a8 8 0 1 0 0-16 8 8 0 0 0 0 16z")
    val Open = line("M15 3h6v6 M10 14 21 3 M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6")
    val Edit = line("M12 20h9 M16.5 3.5a2.12 2.12 0 0 1 3 3L7 19l-4 1 1-4Z")
    val Move = line("M5 12h14 M12 5l7 7-7 7")
    val Refresh = line("M12 8v4l3 3 M3 12a9 9 0 1 0 9-9 9.75 9.75 0 0 0-6.74 2.74L3 8 M3 3v5h5")
    val More = line("M12 5v.01 M12 12v.01 M12 19v.01", width = 3.6f)

    private fun line(path: String, width: Float = 2f, filled: Boolean = false): ImageVector =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = addPathNodes(path),
                fill = if (filled) SolidColor(Color.Black) else null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            .build()
}
