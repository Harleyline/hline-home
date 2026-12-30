package app.orchard.tv.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.orchard.tv.ui.theme.LocalReducedMotion
import app.orchard.tv.ui.theme.Type
import java.time.LocalDateTime
import java.util.Locale

// Fliqlo / Braun 经典哑光炭黑材质色板
private val FlipPureBg = Color(0xFF000000)
private val FlipTopHi = Color(0xFF1C1C20)
private val FlipTopLo = Color(0xFF141417)
private val FlipBotHi = Color(0xFF0F0F12)
private val FlipBotLo = Color(0xFF17171B)
private val FlipDigitInk = Color(0xFFDCDEE4)
private val FlipDigitBot = Color(0xFFCACCD4)
private val FlipPeriodInk = Color(0xFF727580)
private val FlipEdgeHighlight = Color(0x1CFFFFFF)
private val FlipSeamShadow = Color(0xCC000000)

/**
 * 按电视逻辑分辨率自适应计算单个翻页卡片边长（dp），保证 720p 盒子 / 1080p / 4K / 投影仪
 * 均处于黄金视觉占比且绝不溢出。
 */
internal fun computeFlipTileDp(screenWidthDp: Float, screenHeightDp: Float): Float {
    val byHeight = (screenHeightDp - 130f) * 0.68f
    val byWidth = (screenWidthDp - 110f) * 0.44f
    return minOf(byHeight, byWidth).coerceIn(148f, 320f)
}

/**
 * Fliqlo / Braun 经典极简翻页时钟屏保：
 * 使用全尺寸 tileSize 居中绘制 + clipRect 精确裁切上下半片，杜绝任何 Compose 偏移错位。
 */
@Composable
internal fun FlipClockSaver(now: LocalDateTime) {
    val drift = saverDrift(now)
    val dateStr = dateText(now)
    val aside = calendarAside(now)
    val detailStyle = Type.ModuleDetail.copy(color = Color.White, shadow = ChromeShadow)

    val hourText = String.format(Locale.US, "%02d", now.hour)
    val minuteText = String.format(Locale.US, "%02d", now.minute)
    val periodTag = if (now.hour < 12) "AM" else "PM"

    BoxWithConstraints(Modifier.fillMaxSize().background(FlipPureBg)) {
        val tileDp = computeFlipTileDp(maxWidth.value, maxHeight.value)
        val tileSize = tileDp.dp
        val gapDp = (tileDp * 0.11f).coerceIn(18f, 36f).dp
        val padH = (maxWidth.value * 0.058f).coerceIn(28f, 56.dp.value).dp
        val padV = (maxHeight.value * 0.056f).coerceIn(20f, 32.dp.value).dp

        // 顶部严格复用首页设计规范：左上角首页同款日期+农历，右上角首页同款 WeatherModule
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = padH, vertical = padV)
                .graphicsLayer {
                    translationX = drift.x.toPx() * 0.5f
                    translationY = drift.y.toPx() * 0.5f
                },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BasicText(dateStr, style = detailStyle)
                if (!aside.isNullOrBlank()) {
                    BasicText(aside, style = detailStyle.copy(fontWeight = FontWeight.Medium))
                }
            }
            WeatherModule(large = false, alignEnd = true, onPillLine = false)
        }

        // 中央双机械翻页卡片
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .graphicsLayer {
                    translationX = drift.x.toPx()
                    translationY = drift.y.toPx()
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gapDp),
        ) {
            FlipCard(value = hourText, tileSize = tileSize, cornerTag = periodTag)
            FlipCard(value = minuteText, tileSize = tileSize, cornerTag = null)
        }
    }
}

@Composable
private fun FlipCard(
    value: String,
    tileSize: Dp,
    cornerTag: String?,
) {
    val reduced = LocalReducedMotion.current
    var shown by remember { mutableStateOf(value) }
    var prev by remember { mutableStateOf(value) }
    val flip = remember { Animatable(1f) }

    LaunchedEffect(value) {
        if (value == shown) return@LaunchedEffect
        prev = shown
        shown = value
        if (reduced) {
            flip.snapTo(1f)
            prev = value
        } else {
            flip.snapTo(0f)
            flip.animateTo(0.5f, tween(200, easing = FastOutLinearInEasing))
            flip.animateTo(1f, tween(240, easing = LinearOutSlowInEasing))
            prev = value
        }
    }

    val corner = tileSize * 0.088f
    val localDensity = LocalDensity.current
    val density = localDensity.density
    val safeFontScale = localDensity.fontScale.coerceAtLeast(0.8f)

    // 使用工程内置 Inter Display，适度留白不与 AM/PM 碰撞
    val baseStyle = TextStyle(
        fontSize = (tileSize.value * 0.56f / safeFontScale).sp,
        fontWeight = FontWeight.SemiBold,
        fontFamily = Type.ModuleNumber.fontFamily,
        letterSpacing = (-tileSize.value * 0.02f / safeFontScale).sp,
        fontFeatureSettings = "tnum",
    )
    val topStyle = baseStyle.copy(color = FlipDigitInk)
    val botStyle = baseStyle.copy(color = FlipDigitBot)

    val p = flip.value
    val flipping = p < 1f

    Box(
        modifier = Modifier
            .size(tileSize, tileSize)
            .shadow(24.dp, RoundedCornerShape(corner), ambientColor = Color.Black, spotColor = Color.Black)
            .clip(RoundedCornerShape(corner))
            .background(FlipPureBg),
    ) {
        // 静态上半片（目标新数字，clipRect 精确裁切 0..h/2）
        FlipHalfLayer(
            text = shown,
            isTop = true,
            tileSize = tileSize,
            style = topStyle,
        )
        // 静态下半片（翻页前半段保持旧数字，过中轴后切为新数字，clipRect 精确裁切 h/2..h）
        FlipHalfLayer(
            text = if (flipping && p < 0.5f) prev else shown,
            isTop = false,
            tileSize = tileSize,
            style = botStyle,
        )

        // 3D 机械翻页动态折片（TransformOrigin.Center 正好是卡片正中轴！）
        if (flipping) {
            if (p < 0.5f) {
                val deg = -180f * p
                FlipHalfLayer(
                    text = prev,
                    isTop = true,
                    tileSize = tileSize,
                    style = topStyle,
                    shadeAlpha = p * 0.7f,
                    modifier = Modifier.graphicsLayer {
                        rotationX = deg
                        transformOrigin = TransformOrigin.Center
                        cameraDistance = 16f * density
                    },
                )
            } else {
                val deg = 180f * (1f - p)
                FlipHalfLayer(
                    text = shown,
                    isTop = false,
                    tileSize = tileSize,
                    style = botStyle,
                    shadeAlpha = (1f - p) * 0.6f,
                    modifier = Modifier.graphicsLayer {
                        rotationX = deg
                        transformOrigin = TransformOrigin.Center
                        cameraDistance = 16f * density
                    },
                )
            }
        }

        // 中央极细物理切缝 + 下方柔和折痕投影
        Box(
            Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .height(3.dp)
                .background(FlipPureBg),
        )
        Box(
            Modifier
                .align(Alignment.Center)
                .offset(y = 6.dp)
                .fillMaxWidth()
                .height(10.dp)
                .background(
                    Brush.verticalGradient(listOf(FlipSeamShadow, Color.Transparent))
                ),
        )

        // 整体外轮廓极细 1px 顶光微边
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    val r = corner.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(listOf(FlipEdgeHighlight, Color.Transparent, Color(0x0AFFFFFF))),
                        topLeft = Offset(0.5f, 0.5f),
                        size = Size(size.width - 1f, size.height - 1f),
                        cornerRadius = CornerRadius(r, r),
                        style = Stroke(width = 1.dp.toPx()),
                    )
                },
        )

        // 左上角低调 AM / PM 标记
        if (cornerTag != null) {
            BasicText(
                cornerTag,
                style = TextStyle(
                    color = FlipPeriodInk,
                    fontSize = (tileSize.value * 0.056f / safeFontScale).sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = Type.ModuleNumber.fontFamily,
                    letterSpacing = 1.5.sp,
                ),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = tileSize * 0.07f, top = tileSize * 0.06f),
            )
        }
    }
}

/**
 * 全尺寸 tileSize × tileSize 居中绘制数字，再用 drawWithContent + clipRect 精确裁切上半片或下半片。
 * 这样上下两半数字 100% 在同一坐标系完全对齐，绝不会出现下半片偏移丢失。
 */
@Composable
private fun FlipHalfLayer(
    text: String,
    isTop: Boolean,
    tileSize: Dp,
    style: TextStyle,
    shadeAlpha: Float = 0f,
    modifier: Modifier = Modifier,
) {
    val brush = if (isTop) {
        Brush.verticalGradient(listOf(FlipTopHi, FlipTopLo))
    } else {
        Brush.verticalGradient(listOf(FlipBotHi, FlipBotLo))
    }
    Box(
        modifier = modifier
            .size(tileSize, tileSize)
            .drawWithContent {
                val mid = size.height / 2f
                if (isTop) {
                    clipRect(0f, 0f, size.width, mid) {
                        this@drawWithContent.drawContent()
                    }
                } else {
                    clipRect(0f, mid, size.width, size.height) {
                        this@drawWithContent.drawContent()
                    }
                }
            }
            .background(brush),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text, style = style, maxLines = 1)
        if (shadeAlpha > 0.01f) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = shadeAlpha)))
        }
    }
}
