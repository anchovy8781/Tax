package com.weltax.downloader.ui

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.weltax.downloader.data.Thumbnails

/** Material 없이 쓰는 글자. 색과 크기는 항상 [WxType] 스타일로 정한다. */
@Composable
fun Txt(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = style,
        overflow = if (maxLines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
        maxLines = maxLines,
    )
}

@Composable
fun Wordmark(modifier: Modifier = Modifier, compact: Boolean = false) {
    val style = if (compact) {
        WxType.Wordmark.copy(fontSize = 40.sp, lineHeight = 40.sp, letterSpacing = (-1.5).sp)
    } else {
        WxType.Wordmark
    }
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Txt("Weltax", style)
        Spacer(Modifier.width(if (compact) 4.dp else 6.dp))
        Box(
            Modifier
                .padding(bottom = if (compact) 7.dp else 12.dp)
                .size(if (compact) 8.dp else 14.dp)
                .background(Wx.Yellow),
        )
    }
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(if (enabled) Wx.Yellow else Wx.White.copy(alpha = 0.16f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Txt(
            text,
            WxType.Button.copy(color = if (enabled) Wx.Ink else Wx.Soft),
        )
    }
}

@Composable
fun OutlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .border(2.dp, if (enabled) Wx.White else Wx.Hairline, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Txt(
            text,
            WxType.Button.copy(color = if (enabled) Wx.White else Wx.Soft),
        )
    }
}

/** 밑줄 글자 버튼. 터치 영역은 48dp 이상으로 맞춘다. */
@Composable
fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Txt(
            text,
            WxType.Label.copy(
                textDecoration = TextDecoration.Underline,
                color = if (enabled) Wx.White else Wx.Soft,
            ),
        )
    }
}

/** 라디오 묶음. 고른 항목은 노랑으로 채운다. */
@Composable
fun <T> ChoiceRow(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (option in options) {
            val isSelected = option == selected
            val shape = RoundedCornerShape(4.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(shape)
                    .background(if (isSelected) Wx.Yellow else Color.Transparent)
                    .border(2.dp, if (isSelected) Wx.Yellow else Wx.Hairline, shape)
                    .selectable(
                        selected = isSelected,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = { onSelect(option) },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Txt(
                    label(option),
                    WxType.Label.copy(color = if (isSelected) Wx.Ink else Wx.White),
                )
            }
        }
    }
}

@Composable
fun CheckRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit, text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(26.dp)
                .border(2.dp, if (checked) Wx.Yellow else Wx.White, RoundedCornerShape(4.dp))
                .background(if (checked) Wx.Yellow else Color.Transparent, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Canvas(Modifier.size(16.dp)) {
                    val w = size.width
                    val h = size.height
                    val stroke = 3.dp.toPx()
                    drawLine(Wx.Ink, Offset(w * 0.1f, h * 0.55f), Offset(w * 0.4f, h * 0.85f), stroke)
                    drawLine(Wx.Ink, Offset(w * 0.4f, h * 0.85f), Offset(w * 0.92f, h * 0.15f), stroke)
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Txt(text, WxType.Body, Modifier.weight(1f))
    }
}

/** 밑줄만 있는 링크 입력칸. */
@Composable
fun LinkField(
    value: String,
    onValueChange: (String) -> Unit,
    onGo: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = true,
        textStyle = WxType.Input,
        cursorBrush = SolidColor(Wx.Yellow),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { onGo() }),
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = Texts.LinkLabel },
        decorationBox = { inner ->
            Column {
                Box(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
                    if (value.isEmpty()) {
                        Txt(
                            Texts.LinkHint,
                            WxType.Input.copy(color = Wx.Soft.copy(alpha = 0.75f)),
                        )
                    }
                    inner()
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(Wx.White),
                )
            }
        },
    )
}

enum class MeterMode {
    /** 진행률만큼 채운다. */
    Determinate,

    /** 진행률만큼 채우고, 변환 중에는 채워진 막대가 숨 쉬듯 깜빡인다. */
    Pulse,

    /** 진행률을 모를 때 왼쪽에서 오른쪽으로 쓸고 지나간다. */
    Sweep,
}

@Composable
fun rememberAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    return remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
    }
}

/**
 * 막대 미터. 막대 높이는 영상 id 에서 정해지는 고정된 모양이라 영상마다 다른 파형처럼 보인다.
 * 모션은 사용자가 시작한 작업의 진행을 보여줄 때만 쓰고, 시스템에서 애니메이션을 끄면 멈춘다.
 */
@Composable
fun BarMeter(
    seed: String,
    fraction: Float,
    mode: MeterMode,
    description: String,
    modifier: Modifier = Modifier,
    height: Dp = 96.dp,
) {
    val animate = rememberAnimationsEnabled()
    val heights = remember(seed) { barHeights(seed, BAR_COUNT) }

    var shown = fraction.coerceIn(0f, 1f)
    var alpha = 1f
    if (animate && mode == MeterMode.Pulse) {
        val transition = rememberInfiniteTransition(label = "pulse")
        alpha = transition.animateFloat(
            initialValue = 0.55f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
            label = "pulseAlpha",
        ).value
    } else if (mode == MeterMode.Sweep) {
        shown = if (animate) {
            val transition = rememberInfiniteTransition(label = "sweep")
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing), RepeatMode.Restart),
                label = "sweepFraction",
            ).value
        } else {
            0.35f
        }
    }

    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(fraction.coerceIn(0f, 1f), 0f..1f)
            },
    ) {
        val n = heights.size
        val gap = 4.dp.toPx()
        val barWidth = (size.width - gap * (n - 1)) / n
        val filled = shown * n
        for (i in 0 until n) {
            val barHeight = size.height * heights[i]
            val on = (i + 1) <= filled + 0.0001f
            drawRect(
                color = if (on) Wx.Yellow.copy(alpha = alpha) else Wx.White.copy(alpha = 0.22f),
                topLeft = Offset(i * (barWidth + gap), size.height - barHeight),
                size = Size(barWidth, barHeight),
            )
        }
    }
}

private const val BAR_COUNT = 30

/** id 문자열에서 결정되는 0.22..1.0 사이의 막대 높이. 같은 id 는 항상 같은 모양. */
internal fun barHeights(seed: String, count: Int): FloatArray {
    var state = seed.fold(2166136261L) { hash, ch -> ((hash xor ch.code.toLong()) * 16777619L) and 0xFFFFFFFFL }
    return FloatArray(count) {
        state = (state * 1664525L + 1013904223L) and 0xFFFFFFFFL
        0.22f + 0.78f * (((state ushr 8) and 0xFFFFL).toFloat() / 65535f)
    }
}

@Composable
fun Thumbnail(url: String, modifier: Modifier = Modifier) {
    val bitmap by produceState<ImageBitmap?>(null, url) {
        value = Thumbnails.load(url)?.asImageBitmap()
    }
    Box(
        modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(4.dp))
            .background(Wx.Deep),
    ) {
        bitmap?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
