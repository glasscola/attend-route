package app.attendroute.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * 선형 아이콘(24 격자, 선 굵기 2, 둥근 끝). 외부 아이콘 라이브러리 없이 직접 그린다.
 * 색은 Icon(tint)으로 칠한다.
 */
object LineIcons {
    val Today: ImageVector = line(
        "Today",
        "M5 5h14v15H5z M5 10h14 M8.5 3v4 M15.5 3v4 M9 15l2 2l4-4",
    )
    val Places: ImageVector = line(
        "Places",
        "M9 6h11 M9 12h11 M9 18h11",
        dots = "M4.5 6h0.01 M4.5 12h0.01 M4.5 18h0.01",
    )
    val Settings: ImageVector = line("Settings", gearPath() + " M15 12a3 3 0 1 1 -6 0a3 3 0 1 1 6 0z")
    val Check: ImageVector = line("Check", "M5 12.5l4.5 4.5L19 7.5")
    val ArrowRight: ImageVector = line("ArrowRight", "M5 12h14 M13 6l6 6l-6 6")
    val ArrowUp: ImageVector = line("ArrowUp", "M12 19V5 M6 11l6-6l6 6")
    val ArrowDown: ImageVector = line("ArrowDown", "M12 5v14 M6 13l6 6l6-6")
    val Plus: ImageVector = line("Plus", "M12 5v14 M5 12h14")
    /** Android 공유 아이콘(점 세 개를 이은 모양). 등록 안내에 쓴다. */
    val Share: ImageVector = line(
        "Share",
        "M21 5a3 3 0 1 1 -6 0a3 3 0 1 1 6 0z M9 12a3 3 0 1 1 -6 0a3 3 0 1 1 6 0z " +
            "M21 19a3 3 0 1 1 -6 0a3 3 0 1 1 6 0z M8.7 10.6l6.6-3.9 M8.7 13.4l6.6 3.9",
    )
    val Pause: ImageVector = line("Pause", "M9 6v12 M15 6v12", width = 3f)
    val CheckCircle: ImageVector = line("CheckCircle", "M21 12a9 9 0 1 1 -18 0a9 9 0 1 1 18 0z M8 12.5l3 3l5-6")

    private fun line(name: String, d: String, dots: String? = null, width: Float = 2f): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            addPath(
                pathData = addPathNodes(d),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = width,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            if (dots != null) {
                addPath(
                    pathData = addPathNodes(dots),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 3f,
                    strokeLineCap = StrokeCap.Round,
                )
            }
        }.build()

    /** 톱니 8개짜리 바퀴 외곽선(중심 12,12). */
    private fun gearPath(): String {
        val teeth = 8
        val outer = 9.6
        val inner = 7.4
        val sb = StringBuilder()
        for (i in 0 until teeth) {
            val base = 2 * Math.PI * i / teeth
            val step = 2 * Math.PI / teeth
            // 이빨 하나: 안쪽 → 바깥 → 바깥 → 안쪽
            val pts = listOf(
                inner to base - step * 0.30,
                outer to base - step * 0.18,
                outer to base + step * 0.18,
                inner to base + step * 0.30,
            )
            pts.forEachIndexed { j, (r, a) ->
                val x = 12 + r * cos(a)
                val y = 12 + r * sin(a)
                sb.append(if (i == 0 && j == 0) "M" else "L")
                sb.append("%.2f %.2f ".format(java.util.Locale.US, x, y))
            }
        }
        sb.append("Z")
        return sb.toString()
    }
}
