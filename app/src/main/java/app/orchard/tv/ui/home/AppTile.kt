package app.orchard.tv.ui.home

import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.KeyEvent as NativeKeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import app.orchard.tv.apps.AppEntry
import app.orchard.tv.apps.TileArt
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import app.orchard.tv.settings.HLineSettings
import app.orchard.tv.system.Sounds
import app.orchard.tv.ui.components.isSelect
import app.orchard.tv.ui.components.baked
import app.orchard.tv.ui.components.frozen
import app.orchard.tv.ui.components.smoothMask
import app.orchard.tv.ui.components.smoothRectPath
import app.orchard.tv.system.DiagLog
import app.orchard.tv.ui.theme.LocalReducedMotion
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.Type
import app.orchard.tv.ui.components.DiagLayers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt

// D-pad remotes give no tilt to follow, so the lift itself has to read from across the room.
private const val FOCUSED_SCALE = 1.15f
private const val PRESSED_SCALE = 1.05f

/**
 * A tile's rest bounds grown about their middle to its size when focused: where the launch
 * animation starts, since the focused tile is what the viewer sees.
 */
fun Rect.asFocusedTile(): Rect {
    val dx = width * (FOCUSED_SCALE - 1f) / 2f
    val dy = height * (FOCUSED_SCALE - 1f) / 2f
    return Rect(left - dx, top - dy, right + dx, bottom + dy)
}

/** Half a sine wave, so a back-and-forth eases through each turn. */
private val SineEasing = Easing { t -> (1f - cos(PI * t).toFloat()) / 2f }
private val Corner = 12.dp
private const val RIM_AT_REST = 0.07f

private val ShadowBlur = 20.dp
private val ShadowDrop = 16.dp

/**
 * One app on the home screen, drawn the tvOS way: it lifts toward you when focused, a soft light
 * lies across its top edge, its name appears beneath it, and it leans and springs back when you
 * push against the edge of the grid. Adaptive icons keep their two layers, so the logo shifts
 * against its background when the tile leans.
 */
@Composable
fun AppTile(
    app: AppEntry,
    width: Dp,
    height: Dp,
    focusRequester: FocusRequester,
    enabled: Boolean,
    moving: Boolean,
    /** Delay of the first-appearance stagger; null for no entrance (tiles in a folder that just opened). */
    appearDelayMs: Int?,
    onFocused: () -> Unit,
    onClick: (Rect?) -> Unit,
    onLongPress: (Rect?) -> Unit,
    modifier: Modifier = Modifier,
    /** Last tile of its row: Right stops here instead of finding the status pill above. */
    rowEnd: Boolean = false,
    /** False on the glass plate: the top row shows no names there, as on tvOS 26. */
    showName: Boolean = true,
    /** The name sits on the glass plate, which ends just under it: it does not step down past the focus frame. */
    nameOnPlate: Boolean = false,
) {
    val reduced = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    var focused by remember { mutableStateOf(false) }
    // Once per tile: a focused one drawn from its artwork before its face was made.
    val rawLogged = remember { booleanArrayOf(false) }
    var pressed by remember { mutableStateOf(false) }
    var bounds by remember { mutableStateOf<Rect?>(null) }
    var longPressJob by remember { mutableStateOf<Job?>(null) }
    var longFired by remember { mutableStateOf(false) }
    var menuPressed by remember { mutableStateOf(false) }
    val click by rememberUpdatedState(onClick)
    val longPress by rememberUpdatedState(onLongPress)

    // Lean (degrees) and push (px) used by the edge nudge.
    val leanY = remember { Animatable(0f) }
    val leanX = remember { Animatable(0f) }
    val push = remember { Animatable(Offset.Zero, Offset.VectorConverter) }

    val scale by animateFloatAsState(
        targetValue = when {
            reduced -> 1f
            pressed -> PRESSED_SCALE
            focused || moving -> FOCUSED_SCALE
            else -> 1f
        },
        // tvOS 26: the lift settles with a little give rather than snapping flat, and it is soft
        // enough that the light along the tile's inside edge glides instead of jumping.
        animationSpec = if (pressed) tween(150, easing = Motion.EaseOut) else spring(dampingRatio = 0.78f, stiffness = 260f),
        label = "tile-scale",
    )
    val lift by animateFloatAsState(
        targetValue = if (focused || moving) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 220f),
        label = "tile-lift",
    )
    // No frame around the focused tile in this build. The High Contrast style drew a white ring
    // outside the icon; the lift, the arc of light along the top edge and the shadow underneath
    // already read as "selected", and the ring read as a box.

    // tvOS "jiggle" while the app is being moved.
    val wobble = if (moving && !reduced) {
        rememberInfiniteTransition(label = "jiggle").animateFloat(
            initialValue = -1.3f, targetValue = 1.3f,
            // A sine, not a triangle: linear turned back hard at each end and read as a buzz.
            animationSpec = infiniteRepeatable(tween(130, easing = SineEasing), RepeatMode.Reverse),
            label = "jiggle-angle",
        )
    } else null

    // First appearance: a short stagger, so the grid settles in rather than popping on.
    val appear = remember { Animatable(if (reduced || appearDelayMs == null) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (appear.value < 1f && appearDelayMs != null) {
            delay(appearDelayMs.toLong())
            appear.animateTo(1f, tween(420, easing = Motion.EaseOut))
        }
    }

    // One small bump back, as tvOS does: at 0.45 damping it swung past rest and rocked once more.
    fun nudge(dx: Float, dy: Float) {
        if (reduced) return
        scope.launch {
            push.animateTo(Offset(dx * 14f, dy * 14f), tween(90, easing = Motion.EaseOut))
            push.animateTo(Offset.Zero, spring(dampingRatio = 0.65f, stiffness = 520f))
        }
        scope.launch {
            leanY.animateTo(dx * 5f, tween(90, easing = Motion.EaseOut))
            leanY.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = 420f))
        }
        scope.launch {
            leanX.animateTo(-dy * 5f, tween(90, easing = Motion.EaseOut))
            leanX.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = 420f))
        }
    }

    Box(
        modifier
            .size(width, height)
            .graphicsLayer {
                alpha = appear.value
                translationY = (1f - appear.value) * 18.dp.toPx()
            },
    ) {
        if (lift > 0.01f && !HLineSettings.lite && DiagLayers.shows("shadow")) {
            // A lifted tile casts a soft shadow below it, as cards do on tvOS. The system's
            // elevation shadow is too faint to read on a TV; this one is baked, so it costs one
            // image draw while a tile is lifted.
            Canvas(
                Modifier
                    .size(width, height)
                    .graphicsLayer {
                        zoom(scale)
                        rotationY = leanY.value
                        rotationX = leanX.value
                        rotationZ = wobble?.value ?: 0f
                        translationX = push.value.x
                        translationY = push.value.y + ShadowDrop.toPx() * lift
                        cameraDistance = 14f * density
                        alpha = lift
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                    },
            ) {
                val shadow = tileShadow(size.width.roundToInt(), size.height.roundToInt(), Corner.toPx(), ShadowBlur.toPx())
                translate(-shadow.ext, -shadow.ext) { drawImage(shadow.image) }
            }
        }
        Box(
            Modifier
                .size(width, height)
                .onGloballyPositioned { bounds = it.boundsInWindow() }
                .graphicsLayer {
                    zoom(scale)
                    rotationY = leanY.value
                    rotationX = leanX.value
                    rotationZ = wobble?.value ?: 0f
                    translationX = push.value.x
                    translationY = push.value.y
                    cameraDistance = 14f * density
                    // The plain rounded rect holds the continuous outline the tile draws itself,
                    // and the hardware clips to it for free.
                    shape = RoundedCornerShape(Corner)
                    clip = true
                }
                // tvOS: while a tile is up, its top half catches a white arc of light that fades
                // out by the middle — that is what makes it read as bulging toward the viewer —
                // and a brighter line traces the very top edge. The dark shadow underneath (drawn
                // before the tile) is the other half of the same effect.
                .drawWithContent {
                    drawContent()
                    if (lift > 0.01f) {
                        val c = Corner.toPx()
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.55f * lift),
                                0.28f to Color.White.copy(alpha = 0.16f * lift),
                                0.50f to Color.Transparent,
                            ),
                            cornerRadius = CornerRadius(c, c),
                        )
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                0f to Color.White.copy(alpha = 0.85f * lift),
                                0.07f to Color.Transparent,
                            ),
                            cornerRadius = CornerRadius(c, c),
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                }
                .focusRequester(focusRequester)
                .onFocusChanged {
                    if (it.isFocused && !focused) Sounds.focusMoved()
                    focused = it.isFocused
                    if (it.isFocused) onFocused() else {
                        pressed = false
                        longPressJob?.cancel()
                    }
                }
                .onKeyEvent { e ->
                    val code = e.nativeKeyEvent.keyCode
                    val down = e.type == KeyEventType.KeyDown
                    val dir = when (code) {
                        NativeKeyEvent.KEYCODE_DPAD_LEFT -> FocusDirection.Left
                        NativeKeyEvent.KEYCODE_DPAD_RIGHT -> FocusDirection.Right
                        NativeKeyEvent.KEYCODE_DPAD_UP -> FocusDirection.Up
                        NativeKeyEvent.KEYCODE_DPAD_DOWN -> FocusDirection.Down
                        else -> null
                    }
                    if (dir != null) {
                        // A held key repeats: the wall is told once, on the first press, or the tile
                        // stayed pushed and leaning and the limit sound ran on while the key was held.
                        if (down && !focusManager.moveFocus(dir) && e.nativeKeyEvent.repeatCount == 0) {
                            Sounds.limit()
                            when (dir) {
                                FocusDirection.Left -> nudge(-1f, 0f)
                                FocusDirection.Right -> nudge(1f, 0f)
                                FocusDirection.Up -> nudge(0f, -1f)
                                else -> nudge(0f, 1f)
                            }
                        }
                        return@onKeyEvent true
                    }
                    // The Menu key opens the same menu: old remotes (Phicomm boxes) rarely report a
                    // held OK as held. On key-up, and only for a press that began on
                    // this tile, so no release is left over to choose the menu's first row.
                    if (e.nativeKeyEvent.keyCode == NativeKeyEvent.KEYCODE_MENU) {
                        if (down && e.nativeKeyEvent.repeatCount == 0) menuPressed = true
                        else if (e.type == KeyEventType.KeyUp && menuPressed) {
                            menuPressed = false
                            Sounds.select()
                            onLongPress(bounds)
                        }
                        return@onKeyEvent true
                    }
                    if (!e.isSelect()) return@onKeyEvent false
                    if (down) {
                        if (e.nativeKeyEvent.repeatCount > 0 && pressed && !longFired) {
                            // Remotes that auto-repeat a held key report the long press themselves.
                            longPressJob?.cancel()
                            longFired = true
                            pressed = false
                            Sounds.select()
                            onLongPress(bounds)
                        } else if (e.nativeKeyEvent.repeatCount == 0) {
                            pressed = true
                            longFired = false
                            longPressJob?.cancel()
                            longPressJob = scope.launch {
                                delay(550)
                                if (pressed) {
                                    longFired = true
                                    pressed = false
                                    Sounds.select()
                                    onLongPress(bounds)
                                }
                            }
                        }
                    } else if (e.type == KeyEventType.KeyUp) {
                        longPressJob?.cancel()
                        if (pressed && !longFired) {
                            Sounds.select()
                            onClick(bounds)
                        }
                        pressed = false
                    }
                    true
                }
                // Touch: a tap opens the app and a long press opens its menu, both
                // focusing the tile first. The lift that ends a long press belongs to this tile's
                // gesture, so it cannot choose the menu's first row. A drag that scrolls the grid
                // cancels both.
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures(
                        onPress = {
                            pressed = true
                            tryAwaitRelease()
                            pressed = false
                        },
                        onTap = {
                            runCatching { focusRequester.requestFocus() }
                            Sounds.select()
                            click(bounds)
                        },
                        onLongPress = {
                            pressed = false
                            runCatching { focusRequester.requestFocus() }
                            Sounds.select()
                            longPress(bounds)
                        },
                    )
                }
                .focusProperties { if (rowEnd) right = FocusRequester.Cancel }
                .focusable(enabled),
        ) {
            Spacer(Modifier.fillMaxSize().drawWithCache {
                val art = app.art
                val w = size.width.roundToInt()
                val h = size.height.roundToInt()
                val full = IntSize(w, h)
                // The plate is a picture made once: the artwork cut to the continuous outline with
                // its rim, so a tile is one image draw, as before. Cut on the GPU (a path, or masks
                // sampled with the artwork) it took the Xiaomi MFTR0 from 11ms to 15-72ms a frame.
                // There are two, each shown pixel for pixel: one at rest size, and one at the focused
                // size, made the first time the tile is focused. With only the rest one, the focus
                // zoom stretched it and banners read soft; with only the focused one,
                // tiles at rest were shrunk and lost a little.
                val fw = focusedPx(size.width)
                val fh = focusedPx(size.height)
                // Made in the background (TileFaces.prepare). Until it is there the artwork is drawn
                // as it is, inside the layer's rounded clip: nearly the same picture, and the tiles
                // show at once instead of waiting for the faces.
                fun face(fw: Int, fh: Int): ImageBitmap? = TileFaces.ready(art.back, fw, fh)
                    ?: if (TileFaces.background) null
                    else TileFaces.face(art.back, fw, fh, Corner.toPx() * fw / w, 0.5.dp.toPx() * fw / w)
                val shape = BitmapShader(smoothMask(w, h, Corner.toPx()), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                    .apply { setLocalMatrix(Matrix().apply { setScale(size.width / w, size.height / h) }) }
                val rim = tileRim(w, h, Corner.toPx(), 0.5.dp.toPx())
                onDrawBehind {
                    // Plate and logo are placed in the face's pixels; at focus the zoom undoes the scale.
                    val lifted = scale > (1f + FOCUSED_SCALE) / 2f
                    val pw = if (lifted) fw else w
                    val ph = if (lifted) fh else h
                    // Read here so the tile draws again when the faces it waits for are made.
                    TileFaces.version
                    // Lite: no sheen (a shader per frame) and no parallax on the focused tile.
                    val lite = HLineSettings.lite
                    scale(size.width / pw, size.height / ph, pivot = Offset.Zero) {
                        val made = face(pw, ph)
                        if (made != null) drawImage(made)
                        else {
                            // Cut to the outline here too, not only by the layer: Redmi X50 (MiTV-NSOP0,
                            // Novatek, Android 9) showed the focused tile square-cornered as Back
                            // started the screensaver. Only until the face is made.
                            if (!rawLogged[0] && (focused || lift > 0.01f)) { rawLogged[0] = true; DiagLog.i("tile ${app.label} drawn before its face, ${pw}x$ph") }
                            clipPath(smoothRectPath(Rect(0f, 0f, pw.toFloat(), ph.toFloat()), Corner.toPx() * pw / size.width)) {
                                drawImage(art.back, dstSize = IntSize(pw, ph), filterQuality = FilterQuality.Medium)
                            }
                        }
                        art.fore?.let { fore ->
                            val at = art.foreAt
                            // Parallax: the logo travels further than the plate when the tile leans.
                            val px = if (lite) 0f else leanY.value / 7f * pw * 0.035f
                            val py = if (lite) 0f else -leanX.value / 7f * ph * 0.035f
                            drawImage(
                                fore,
                                dstOffset = IntOffset((at.left * pw + px).roundToInt(), (at.top * ph + py).roundToInt()),
                                dstSize = IntSize((at.width * pw).roundToInt(), (at.height * ph).roundToInt()),
                                filterQuality = FilterQuality.Medium,
                            )
                        }
                    }
                    if (lift > 0.01f && !lite) {
                        // Light from above: a soft sheen across the top, brighter where the tile leans toward it.
                        val glintX = size.width * (0.3f + leanY.value / 7f * 0.25f)
                        val glint = RadialGradient(
                            glintX, -size.height * 0.25f, size.width * 0.75f,
                            Color.White.copy(alpha = 0.28f * lift).toArgb(), Color.Transparent.toArgb(), Shader.TileMode.CLAMP,
                        )
                        drawRect(ShaderBrush(ComposeShader(glint, shape, PorterDuff.Mode.DST_IN)), blendMode = BlendMode.Screen)
                    }
                    // A focused tile's rim catches a little more light.
                    if (lift > 0.01f) drawImage(rim, dstSize = full, alpha = 0.08f * lift)
                }
            })
        }

        if (showName) BasicText(
            text = app.label,
            style = Type.Headline.copy(
                textAlign = TextAlign.Center,
                // Names sit on the wallpaper; a soft shadow keeps them readable over bright photos.
                shadow = Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 8f),
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(y = height + 10.dp)
                .requiredSize(width + 36.dp, 24.dp)
                .graphicsLayer {
                    // Only the focused app shows its name. With every name shown, the others stay a
                    // little dimmer than the focused one.
                    alpha = if (HLineSettings.showAllNames) 0.7f + 0.3f * lift else lift
                    // Sits just under the lifted tile, and rises into place as it appears.
                    translationY = height.toPx() * (scale - 1f) / 2f - (1f - lift) * 6.dp.toPx()
                },
        )
    }
}


/**
 * The tile at rest: [back] cut to the continuous outline, with a hairline rim as on tvOS icons so
 * dark artwork still reads against black.
 */
/**
 * A side of the focused tile in pixels: about [FOCUSED_SCALE] times [px], grown by the same whole
 * number of pixels at both ends, so a face of this size lands exactly on the screen's pixels. At
 * 294 px × 1.15 = 338.1 the face drifted across pixel boundaries and was resampled on the screen,
 * which cost about as much sharpness as the stretch it replaced (Xiaomi MiTV-MFTR0).
 */
private fun focusedPx(px: Float): Int {
    val r = px.roundToInt()
    return r + 2 * (r * (FOCUSED_SCALE - 1f) / 2f).roundToInt()
}

/** The tile's zoom for [scale], per axis, so that at [FOCUSED_SCALE] each side is exactly [focusedPx]. */
private fun GraphicsLayerScope.zoom(scale: Float) {
    val t = (scale - 1f) / (FOCUSED_SCALE - 1f)
    scaleX = 1f + t * (focusedPx(size.width) / size.width - 1f)
    scaleY = 1f + t * (focusedPx(size.height) / size.height - 1f)
}

/**
 * Tile faces by artwork and pixel size. A face is a path drawn with anti-aliasing on the CPU: made
 * on a tile's first draw, the whole grid's took the main thread about 120 ms in the frame the tiles
 * first appear on a cold start (Xiaomi MiTV-MFTR0, release build; more on slower TVs). Home makes
 * them on background threads before it shows the tiles ([prepare]); a tile only draws them.
 * Kept while the artwork is: AppCatalog keeps that as long as the app is installed and unchanged.
 */
object TileFaces {
    private val made = java.util.WeakHashMap<ImageBitmap, HashMap<Long, ImageBitmap>>()

    /** Bumped when [prepare] has made a batch; tiles read it while drawing. */
    var version by mutableIntStateOf(0); private set

    /** Set while [prepare] is making faces: a tile then draws its artwork until its face is made. */
    @Volatile var background = false; private set

    /** The size [prepare] last made the faces at rest, packed as in [made]'s keys. */
    @Volatile private var restKey = 0L

    /**
     * Drops the faces at any other size than at rest (the focused ones, about 250 KB each): a tile
     * makes its own again when it is next focused. For the system's low-memory signals.
     */
    fun trimMemory() = synchronized(made) {
        val keep = restKey
        for (sizes in made.values) sizes.keys.retainAll { it == keep }
    }

    fun ready(back: ImageBitmap, w: Int, h: Int): ImageBitmap? =
        synchronized(made) { made[back]?.get((w.toLong() shl 32) or h.toLong()) }

    fun face(back: ImageBitmap, w: Int, h: Int, radius: Float, rimWidth: Float): ImageBitmap {
        val key = (w.toLong() shl 32) or h.toLong()
        synchronized(made) { made[back]?.get(key) }?.let { return it }
        val face = tileFace(back, w, h, radius, rimWidth)
        synchronized(made) { made.getOrPut(back) { HashMap(2) }[key] = face }
        return face
    }

    /**
     * Makes the faces of [arts] at rest on a screen [screenW] px wide at [density], as AppTile will
     * draw them, several at a time; with [focused], the focused faces instead. Off the main thread.
     * Sizes worked out exactly as AppTile's: a face of another size is simply made there.
     */
    suspend fun prepare(arts: List<TileArt>, screenW: Int, density: Float, focused: Boolean = false) = coroutineScope {
        val tileW = restTileWidth((screenW / density).dp, HLineSettings.homeColumns).value * density
        val tileH = tileW * 9f / 16f
        val w = tileW.roundToInt()
        val h = tileH.roundToInt()
        val fw = if (focused) focusedPx(tileW) else w
        val fh = if (focused) focusedPx(tileH) else h
        val radius = Corner.value * density * fw / w
        val rim = 0.5f * density * fw / w
        if (!focused) {
            val key = (w.toLong() shl 32) or h.toLong()
            // Another number of apps a row: the faces at the old size go, focused ones too.
            val resized = restKey != 0L && restKey != key
            restKey = key
            if (resized) trimMemory()
        }
        val todo = arts.distinctBy { System.identityHashCode(it.back) }.filter { ready(it.back, fw, fh) == null }
        if (todo.isEmpty()) return@coroutineScope
        // Only for the faces at rest: the focused ones are made ahead of need, and a tile focused
        // before its turn still makes its own.
        if (!focused) background = true
        try {
            // A few at a time, so the tiles appear in order (and Home's first frames keep a core).
            for (batch in todo.chunked(BATCH)) {
                batch.map { art -> async { runCatching { face(art.back, fw, fh, radius, rim) } } }.awaitAll()
                withContext(Dispatchers.Main) { version++ }
            }
        } finally {
            if (!focused) background = false
        }
    }

    private const val BATCH = 5
}

private fun tileFace(back: ImageBitmap, w: Int, h: Int, radius: Float, rimWidth: Float): ImageBitmap {
    val src = back.asAndroidBitmap()
    val bitmap = createBitmap(w, h)
    android.graphics.Canvas(bitmap).apply {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                .apply { setLocalMatrix(Matrix().apply { setScale(w.toFloat() / src.width, h.toFloat() / src.height) }) }
        }
        drawPath(smoothRectPath(Rect(0f, 0f, w.toFloat(), h.toFloat()), radius).asAndroidPath(), fill)
        drawBitmap(tileRim(w, h, radius, rimWidth, RIM_AT_REST).asAndroidBitmap(), 0f, 0f, null)
    }
    return bitmap.frozen().asImageBitmap()
}

/** The tile's rim: a hairline just inside its continuous outline, white at [alpha] on clear. */
private fun tileRim(w: Int, h: Int, radius: Float, width: Float, alpha: Float = 1f): ImageBitmap = baked(listOf("tile-rim", w, h, radius, width, alpha)) {
    val bitmap = createBitmap(w, h)
    android.graphics.Canvas(bitmap).apply {
        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.White.copy(alpha = alpha).toArgb() }
        drawPath(smoothRectPath(Rect(0f, 0f, w.toFloat(), h.toFloat()), radius).asAndroidPath(), white)
        val inner = smoothRectPath(Rect(width, width, w - width, h - width), radius - width).asAndroidPath()
        drawPath(inner, Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) })
    }
    bitmap.frozen().asImageBitmap()
}

/** A tile's shadow, soft black under its continuous outline; [ext] px of it lie outside the tile on each side. */
private class TileShadow(val image: ImageBitmap, val ext: Float)

private fun tileShadow(w: Int, h: Int, corner: Float, blur: Float): TileShadow = baked(listOf("shadow", w, h, corner, blur)) {
    val ext = ceil(blur * 1.5f)
    val bitmap = createBitmap(w + 2 * ext.toInt(), h + 2 * ext.toInt())
    android.graphics.Canvas(bitmap).apply {
        translate(ext, ext)
        drawPath(
            smoothRectPath(Rect(0f, 0f, w.toFloat(), h.toFloat()), corner).asAndroidPath(),
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.Black.copy(alpha = 0.7f).toArgb()
                maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
            },
        )
    }
    TileShadow(bitmap.frozen().asImageBitmap(), ext)
}

