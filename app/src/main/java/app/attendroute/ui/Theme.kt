package app.attendroute.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A안(미니멀형 · 남은 곳 중심) 색상. 값은 docs/design/2026-12-13-a/README.md 4절. */
object Ink {
    val White = Color(0xFFFFFFFF)
    /** 제목·핵심 숫자·주요 버튼 */
    val Navy = Color(0xFF142338)
    /** 활성화·진행·열기 */
    val Blue = Color(0xFF2454B8)
    /** 보조 설명·완료한 이름·되돌리기 */
    val Sub = Color(0xFF526176)
    /** 빈 원·비선택 기호 */
    val Outline = Color(0xFF778599)
    /** 구분선·진행 막대 바탕 */
    val Divider = Color(0xFFDFE5EC)
    /** 삭제·오류 */
    val Red = Color(0xFFB42318)
}

/** 공통 치수. */
object Dim {
    val Screen = 20.dp
    val Radius = 8.dp
    val DialogRadius = 16.dp
    val ButtonHeight = 52.dp
    val Touch = 48.dp
    val Row = 56.dp
}

/** 공통 글씨 크기. */
object Type {
    val Figure = 56.sp
    val FigureUnit = 22.sp
    val AppTitle = 22.sp
    val Section = 20.sp
    val Button = 17.sp
    val Body = 16.sp
    val Sub = 14.sp
    val Tab = 13.sp
}

private val colors = lightColorScheme(
    primary = Ink.Blue,
    onPrimary = Ink.White,
    secondary = Ink.Navy,
    onSecondary = Ink.White,
    background = Ink.White,
    onBackground = Ink.Navy,
    surface = Ink.White,
    onSurface = Ink.Navy,
    surfaceVariant = Ink.White,
    onSurfaceVariant = Ink.Sub,
    surfaceContainer = Ink.White,
    surfaceContainerHigh = Ink.White,
    surfaceContainerHighest = Ink.White,
    surfaceContainerLow = Ink.White,
    surfaceContainerLowest = Ink.White,
    outline = Ink.Outline,
    outlineVariant = Ink.Divider,
    error = Ink.Red,
    onError = Ink.White,
)

private val typography = Typography(
    bodyLarge = TextStyle(fontSize = Type.Body, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = Type.Sub, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = Type.Sub, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = Type.Button, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
    titleLarge = TextStyle(fontSize = Type.Section, fontWeight = FontWeight.Bold, lineHeight = 28.sp),
)

@Composable
fun AttendTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography) {
        Surface(color = Ink.White, contentColor = Ink.Navy, content = content)
    }
}
