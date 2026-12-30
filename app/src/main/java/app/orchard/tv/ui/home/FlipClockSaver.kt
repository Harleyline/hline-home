package app.orchard.tv.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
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
import androidx.compose.ui.zIndex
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

// 物理重力加速下折 + 落地回弹缓动（参考开源 Split-Flap / Flaply 物理曲线）
private val FlapFallEasing = CubicBezierEasing(0.45f, 0.0f, 1.0f, 0.58f)
private val FlapLandEasing = CubicBezierEasing(0.16f, 0.88f, 0.32f, 1.03f)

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
 * - 顶部日期与天气严格复用首页设计规范（dateText / calendarAside / WeatherModule）；
 * - 翻页核心借鉴开源 Split-Flap 架构：currentText 与 nextText 状态分离，0°→180° 全程 3D
 *   cameraDistance 透视翻折 + 动态落影 + 重力落地物理曲线，杜绝首帧闪烁与直切。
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
        val padH = (maxWidth.value * 0.058f).coerceIn(28f, 56f).dp
        val padV = (maxHeight.value * 0.056f).coerceIn(20f, 32f).dp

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
            SplitFlapCard(value = hourText, tileSize = tileSize, cornerTag = periodTag)
            SplitFlapCard(value = minuteText, tileSize = tileSize, cornerTag = null)
        }
    }
}

/**
 * 开源 Split-Flap 状态机：
 * - [currentText] 在翻页 180° 彻底完成前保持为旧数字；
 * - [nextText] 为即将翻出的新数字；
 * - 0°..90°：静态上半片已露出 [nextText]，活动翻片承载 [currentText] 上半片向下 3D 翻折；
 * - 90°..180°：静态下半片仍为 [currentText]，活动翻片承载 [nextText] 下半片向下 3D 拍落；
 * - 到达 180° 后原子切换 `currentText = nextText` 并归零角度，全程零首帧闪烁。
 */
@Composable
private fun SplitFlapCard(
    value: String,
    tileSize: Dp,
    cornerTag: String?,
) {
    var currentText by remember { mutableStateOf(value) }
    var nextText by remember { mutableStateOf(value) }
    val angle = remember { Animatable(0f) }

    LaunchedEffect(value) {
        if (value == currentText) return@LaunchedEffect
        nextText = value
        angle.snapTo(0f)
        // 上半片受重力加速下折（0° -> 90°），下半片拍落微弹（90° -> 180°），总时长 680ms
        angle.animateTo(90f, tween(durationMillis = 310, easing = FlapFallEasing))
        angle.animateTo(180f, tween(durationMillis = 370, easing = FlapLandEasing))
        currentText = value
        angle.snapTo(0f)
    }

    val corner = tileSize * 0.088f
    val localDensity = LocalDensity.current
    val density = localDensity.density
    val safeFontScale = localDensity.fontScale.coerceAtLeast(0.8f)

    val baseStyle = TextStyle(
        fontSize = (tileSize.value * 0.56f / safeFontScale).sp,
        fontWeight = FontWeight.SemiBold,
        fontFamily = Type.ModuleNumber.fontFamily,
        letterSpacing = (-tileSize.value * 0.02f / safeFontScale).sp,
        fontFeatureSettings = "tnum",
    )
    val topStyle = baseStyle.copy(color = FlipDigitInk)
    val botStyle = baseStyle.copy(color = FlipDigitBot)

    val deg = angle.value
    val flipping = currentText != nextText || deg > 0.01f
    val firstHalf = deg < 90f

    Box(
        modifier = Modifier
            .size(tileSize, tileSize)
            .shadow(24.dp, RoundedCornerShape(corner), ambientColor = Color.Black, spotColor = Color.Black)
            .clip(RoundedCornerShape(corner))
            .background(FlipPureBg),
    ) {
        // 1. 静态底层的上半片：翻页期间直接呈现新数字（等待上方折片翻开露出），翻页前呈现当前数字
        FlipHalfLayer(
            text = if (flipping) nextText else currentText,
            isTop = true,
            tileSize = tileSize,
            style = topStyle,
            // 上方折片刚起掀时给底层新数字投射柔和顶影，翻开越大越明亮
            shadeAlpha = if (flipping && firstHalf) (1f - deg / 90f) * 0.42f else 0f,
            modifier = Modifier.zIndex(0f),
        )

        // 2. 静态底层的下半片：全程保持旧数字直到翻页完成；后半程承受上方拍落折片的递增投影
        FlipHalfLayer(
            text = currentText,
            isTop = false,
            tileSize = tileSize,
            style = botStyle,
            shadeAlpha = if (flipping && !firstHalf) ((deg - 90f) / 90f) * 0.55f else 0f,
            modifier = Modifier.zIndex(0f),
        )

        // 3. 3D 活动机械翻片（zIndex 置于静态上下半片之上，cameraDistance = 8f 呈现真实 3D 景深）
        if (flipping) {
            if (firstHalf) {
                // 0° -> 90°：旧数字上半片绕正中轴向前下折（负角度向下翻转）
                val progress = (deg / 90f).coerceIn(0f, 1f)
                FlipHalfLayer(
                    text = currentText,
                    isTop = true,
                    tileSize = tileSize,
                    style = topStyle,
                    shadeAlpha = progress * 0.62f,
                    modifier = Modifier
                        .zIndex(2f)
                        .graphicsLayer {
                            rotationX = -deg
                            transformOrigin = TransformOrigin.Center
                            cameraDistance = 8f * density
                        },
                )
            } else {
                // 90° -> 180°：新数字下半片从垂直状态向前拍落至水平（+90° -> 0°）
                val progress = ((deg - 90f) / 90f).coerceIn(0f, 1f)
                FlipHalfLayer(
                    text = nextText,
                    isTop = false,
                    tileSize = tileSize,
                    style = botStyle,
                    shadeAlpha = (1f - progress) * 0.52f,
                    modifier = Modifier
                        .zIndex(2f)
                        .graphicsLayer {
                            rotationX = 180f - deg
                            transformOrigin = TransformOrigin.Center
                            cameraDistance = 8f * density
                        },
                )
            }
        }

        // 4. 中央物理切缝 + 下方柔和折痕投影
        Box(
            Modifier
                .align(Alignment.Center)
                .zIndex(3f)
                .fillMaxWidth()
                .height(3.dp)
                .background(FlipPureBg),
        )
        Box(
            Modifier
                .align(Alignment.Center)
                .zIndex(3f)
                .offset(y = 6.dp)
                .fillMaxWidth()
                .height(10.dp)
                .background(
                    Brush.verticalGradient(listOf(FlipSeamShadow, Color.Transparent))
                ),
        )

        // 5. 整体外轮廓极细 1px 顶光微边
        Box(
            Modifier
                .fillMaxSize()
                .zIndex(4f)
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

        // 6. 左上角低调 AM / PM 标记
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
                    .zIndex(4f)
                    .padding(start = tileSize * 0.07f, top = tileSize * 0.06f),
            )
        }
    }
}

/**
 * 全尺寸 tileSize × tileSize 居中绘制数字，再用 drawWithContent + clipRect 精确裁切上半片或下半片。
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
