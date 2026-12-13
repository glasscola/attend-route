package app.attendroute.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

private val buttonShape = RoundedCornerShape(Dim.Radius)
private val buttonPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)

/** 상단: 파랑·남색 사선 두 개 + "출석 루트". 사선은 장식이다. */
@Composable
fun BrandBar(title: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Ink.White)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = Dim.Screen, end = Dim.Screen, top = 18.dp, bottom = 10.dp)
            .semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(width = 26.dp, height = 20.dp)) {
            val h = size.height
            val w = 6.dp.toPx()
            val lean = 7.dp.toPx()
            listOf(0f to Ink.Blue, 10.dp.toPx() to Ink.Navy).forEach { (x, c) ->
                val p = Path().apply {
                    moveTo(x + lean, 0f)
                    lineTo(x + lean + w, 0f)
                    lineTo(x + w, h)
                    lineTo(x, h)
                    close()
                }
                drawPath(p, c)
            }
        }
        Spacer(Modifier.width(10.dp))
        Text(title, fontSize = Type.AppTitle, fontWeight = FontWeight.Bold, color = Ink.Navy)
    }
}

/** 하단 탐색: 오늘·장소·설정 각 1/3 폭, 선형 아이콘과 글자. */
@Composable
fun BottomTabs(selected: Int, items: List<Pair<String, ImageVector>>, onSelect: (Int) -> Unit) {
    Column(Modifier.background(Ink.White).windowInsetsPadding(WindowInsets.navigationBars)) {
        Line()
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
            items.forEachIndexed { i, (label, icon) ->
                val on = i == selected
                val c = if (on) Ink.Blue else Ink.Sub
                Column(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 64.dp)
                        .selectable(selected = on, role = Role.Tab, onClick = { onSelect(i) })
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(icon, contentDescription = null, tint = c, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.height(2.dp))
                    Text(
                        label, fontSize = Type.Tab, color = c,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

/** 채움 버튼(남색). 주요 조작. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leading: ImageVector? = null,
    trailing: ImageVector? = null,
    color: Color = Ink.Navy,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = Dim.ButtonHeight),
        shape = buttonShape,
        contentPadding = buttonPadding,
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = Ink.White,
            disabledContainerColor = Ink.Divider,
            disabledContentColor = Ink.Sub,
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
    ) {
        ButtonContent(text, leading, trailing)
    }
}

/** 테두리 버튼(남색 선). 보조 조작. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leading: ImageVector? = null,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = Dim.ButtonHeight),
        shape = buttonShape,
        contentPadding = buttonPadding,
        border = BorderStroke(1.5.dp, if (enabled) Ink.Navy else Ink.Divider),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Ink.White,
            contentColor = Ink.Navy,
            disabledContentColor = Ink.Outline,
        ),
    ) {
        ButtonContent(text, leading, null)
    }
}

@Composable
private fun RowScope.ButtonContent(text: String, leading: ImageVector?, trailing: ImageVector?) {
    if (trailing != null) {
        // 가운데 글자 + 오른쪽 끝 화살표(가로 전체 버튼에서만 쓴다).
        Box(Modifier.weight(1f)) {
            Text(
                text, fontSize = Type.Button, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 28.dp),
            )
            Icon(trailing, null, modifier = Modifier.size(24.dp).align(Alignment.CenterEnd))
        }
    } else {
        if (leading != null) {
            Icon(leading, null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, fontSize = Type.Button, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

/** 글자 버튼(열기·되돌리기·수정 등). 터치 영역 48dp 이상. */
@Composable
fun TextAction(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Ink.Blue,
    enabled: Boolean = true,
    description: String? = null,
    horizontalPadding: Dp = 12.dp,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
            .heightIn(min = Dim.Touch)
            .widthIn(min = Dim.Touch)
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
        shape = buttonShape,
        contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 8.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = color, disabledContentColor = Ink.Outline),
    ) {
        Text(text, fontSize = Type.Body, fontWeight = FontWeight.SemiBold)
    }
}

/** 아이콘만 있는 버튼(위로·아래로). */
@Composable
fun IconAction(icon: ImageVector, description: String, onClick: () -> Unit, tint: Color = Ink.Navy) {
    IconButton(onClick = onClick, modifier = Modifier.size(Dim.Touch)) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** 세로 구분선(도구 사이). */
@Composable
fun VBar() {
    Box(Modifier.width(1.dp).height(20.dp).background(Ink.Divider))
}

/** 가로 구분선 1dp. */
@Composable
fun Line(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier, thickness = 1.dp, color = Ink.Divider)
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, fontSize = Type.Section, fontWeight = FontWeight.Bold, color = Ink.Navy,
        modifier = modifier.semantics { heading() },
    )
}

/** 큰 숫자 + 단위(예: 2곳, 3초 뒤 포인트 출석). 숫자 폭은 고정폭 숫자로 맞춘다. */
@Composable
fun Figure(number: String, unit: String, modifier: Modifier = Modifier) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontSize = Type.Figure, fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum")) {
                append(number)
            }
            withStyle(SpanStyle(fontSize = Type.FigureUnit, fontWeight = FontWeight.Bold)) { append(unit) }
        },
        color = Ink.Navy,
        modifier = modifier,
    )
}

/** 진행 막대(높이 6dp). fraction = 완료 / 전체. */
@Composable
fun ProgressLine(fraction: Float, modifier: Modifier = Modifier) {
    val f = fraction.coerceIn(0f, 1f)
    Box(
        modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Ink.Divider),
    ) {
        if (f > 0f) Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(Ink.Blue))
    }
}

enum class Mark { DONE, NEXT, WAITING, SKIPPED }

/** 목록의 상태 기호(22dp). 완료=파란 원+흰 체크, 다음=파란 겹원, 남음=회색 빈 원, 건너뜀=회색 원+가로선. */
@Composable
fun StatusMark(mark: Mark, modifier: Modifier = Modifier) {
    Canvas(modifier.size(22.dp)) {
        val r = size.minDimension / 2
        val c = center
        when (mark) {
            Mark.DONE -> {
                drawCircle(Ink.Blue, r, c)
                val p = Path().apply {
                    moveTo(c.x - r * 0.42f, c.y + r * 0.02f)
                    lineTo(c.x - r * 0.10f, c.y + r * 0.34f)
                    lineTo(c.x + r * 0.45f, c.y - r * 0.30f)
                }
                drawPath(p, Color.White, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            Mark.NEXT -> {
                val w = 2.dp.toPx()
                drawCircle(Ink.Blue, r - w / 2, c, style = Stroke(w))
                drawCircle(Ink.Blue, r * 0.42f, c)
            }
            Mark.WAITING -> {
                val w = 1.5.dp.toPx()
                drawCircle(Ink.Outline, r - w / 2, c, style = Stroke(w))
            }
            Mark.SKIPPED -> {
                val w = 1.5.dp.toPx()
                drawCircle(Ink.Outline, r - w / 2, c, style = Stroke(w))
                drawLine(Ink.Outline, Offset(c.x - r * 0.45f, c.y), Offset(c.x + r * 0.45f, c.y), 2.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

/** 안내 묶음(첫 실행 자동 등록, 알림 허용). 그림자 없이 얇은 선만 쓴다. */
@Composable
fun Notice(
    title: String,
    body: String? = null,
    modifier: Modifier = Modifier,
    accent: Color = Ink.Blue,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .border(1.dp, Ink.Divider, RoundedCornerShape(Dim.Radius))
            .clip(RoundedCornerShape(Dim.Radius)),
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(accent))
        Column(Modifier.weight(1f).padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 6.dp)) {
            Text(title, fontSize = Type.Body, fontWeight = FontWeight.SemiBold, color = Ink.Navy)
            if (body != null) Text(body, fontSize = Type.Sub, color = Ink.Sub, modifier = Modifier.padding(top = 2.dp))
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }
}

/** 장소 켜기·끄기 스위치. */
@Composable
fun AppSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, description: String) {
    Box(Modifier.size(width = 64.dp, height = Dim.Touch), contentAlignment = Alignment.Center) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = description },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Ink.White,
                checkedTrackColor = Ink.Blue,
                checkedBorderColor = Ink.Blue,
                uncheckedThumbColor = Ink.White,
                uncheckedTrackColor = Color(0xFFC4CCD6),
                uncheckedBorderColor = Color(0xFFC4CCD6),
            ),
        )
    }
}

@Composable
fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = Ink.Blue,
    unfocusedBorderColor = Ink.Outline,
    focusedLabelColor = Ink.Blue,
    unfocusedLabelColor = Ink.Sub,
    cursorColor = Ink.Blue,
    focusedTextColor = Ink.Navy,
    unfocusedTextColor = Ink.Navy,
    errorBorderColor = Ink.Red,
    errorLabelColor = Ink.Red,
    errorSupportingTextColor = Ink.Red,
    errorCursorColor = Ink.Red,
    focusedSupportingTextColor = Ink.Sub,
    unfocusedSupportingTextColor = Ink.Sub,
)

val FieldShape = RoundedCornerShape(Dim.Radius)

/**
 * 공통 대화상자: 흰색, 반경 16dp, 안쪽 20dp, 제목 20sp.
 * [scroll]이 true면 본문을 스크롤한다(목록·격자처럼 스스로 스크롤하는 본문은 false).
 */
@Composable
fun AppDialog(
    title: String,
    onDismiss: () -> Unit,
    titleIcon: ImageVector? = null,
    scroll: Boolean = true,
    actions: @Composable ColumnScope.() -> Unit = {},
    body: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(Dim.DialogRadius), color = Ink.White, contentColor = Ink.Navy) {
            Column(Modifier.padding(Dim.Screen)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.semantics { heading() }) {
                    if (titleIcon != null) {
                        Icon(titleIcon, null, tint = Ink.Blue, modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(10.dp))
                    }
                    Text(title, fontSize = Type.Section, fontWeight = FontWeight.Bold, color = Ink.Navy)
                }
                Spacer(Modifier.height(12.dp))
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = body,
                )
                Spacer(Modifier.height(16.dp))
                actions()
            }
        }
    }
}

/** 대화상자 아래쪽 오른쪽 정렬 버튼 줄. */
@Composable
fun DialogActions(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** 본문 글씨 크기 상수 sp를 쓰는 보조 문구. */
@Composable
fun SubText(text: String, modifier: Modifier = Modifier, color: Color = Ink.Sub) {
    Text(text, fontSize = Type.Sub, color = color, modifier = modifier, lineHeight = 20.sp)
}
