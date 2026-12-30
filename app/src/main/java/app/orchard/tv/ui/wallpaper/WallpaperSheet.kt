package app.orchard.tv.ui.wallpaper

import android.app.Activity
import android.os.Build
import android.view.KeyEvent as NativeKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.orchard.tv.BuildConfig
import app.orchard.tv.R
import app.orchard.tv.system.UsageReport
import app.orchard.tv.settings.HLineSettings
import app.orchard.tv.settings.AppLanguage
import app.orchard.tv.settings.UiSounds
import app.orchard.tv.settings.Effects
import app.orchard.tv.ui.components.Pressable
import app.orchard.tv.ui.components.LocalRowBook
import app.orchard.tv.ui.components.LocalRowKey
import app.orchard.tv.ui.components.RowBook
import app.orchard.tv.ui.components.consumeTaps
import app.orchard.tv.ui.components.dismissOnTap
import app.orchard.tv.ui.components.liquidGlass
import app.orchard.tv.ui.theme.Glyph
import app.orchard.tv.ui.theme.GlyphIcon
import app.orchard.tv.ui.theme.LocalReducedMotion
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.Palette
import app.orchard.tv.ui.theme.Type
import app.orchard.tv.ui.theme.scriptFamily
import androidx.compose.ui.text.font.FontFamily
import app.orchard.tv.wallpaper.PhoneServer
import app.orchard.tv.wallpaper.HLineFormats
import app.orchard.tv.wallpaper.HLineFilms
import app.orchard.tv.wallpaper.HLineQuality
import app.orchard.tv.wallpaper.ScreensaverMode
import app.orchard.tv.system.SystemScreensaver
import app.orchard.tv.wallpaper.Wallpaper
import app.orchard.tv.wallpaper.WallpaperKind
import app.orchard.tv.wallpaper.Wallpapers
import app.orchard.tv.weather.Weather
import app.orchard.tv.weather.Cities
import app.orchard.tv.weather.WeatherKind
import app.orchard.tv.ui.home.appLocale
import app.orchard.tv.ui.home.WeatherTurns
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.Size
import app.orchard.tv.ui.home.tempText

/**
 * Wallpaper and screensaver, chosen on the TV. A sheet rises from the bottom and leaves the top of
 * the screen showing Home, so a new wallpaper can be seen the moment it is chosen. A QR code on the
 * right opens the same settings on a phone, where sending photos is easy.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun WallpaperSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    hiddenCount: Int,
    onHiddenApps: () -> Unit,
    onStartScreensaver: () -> Unit,
    onPin: (on: Boolean) -> Unit,
    /** The version line's button: look for a new build, then show the update page. */
    onCheckUpdate: () -> Unit = {},
    /** The sheet is all the way in (true) or not: Home need not draw under it then ([SheetCovers]). */
    onSettled: (Boolean) -> Unit = {},
    /** Draw the closed sheet once, nearly clear, so that its first opening is not its first draw (HomeScreen). */
    warm: Boolean = false,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var phoneUrl by remember { mutableStateOf<String?>(null) }
    var qr by remember { mutableStateOf<ImageBitmap?>(null) }
    // Two pickers open over the sheet: the language's, and the towns' the weather takes turns through.
    var languagePicker by remember { mutableStateOf(false) }
    var citiesUp by remember { mutableStateOf(false) }
    // The phone's code for the weather section, beside the towns' rows: a city is added on the
    // phone, where it can be typed and searched worldwide (the owner, 11-03).
    var weatherQr by remember { mutableStateOf<ImageBitmap?>(null) }
    // Either picker over the sheet: the screen behind it goes frosted, as behind Hidden Apps.
    val pickerUp = languagePicker || citiesUp
    // Which one was last open, so the sheet can take the remote back when it closes: the panel
    // goes away with the focus it held, and the sheet then sat cursorless until a tap.
    var pickerWas by remember { mutableStateOf<String?>(null) }
    // The cursor's home on the panel: the first row of the section that is open. Right out of the
    // rail lands here, whatever row the remote happened to leave last (the owner's second rule).
    val firstRow = remember { FocusRequester() }
    // Where the cursor was last, per section: Right out of the rail goes back to that row.
    val book = remember { RowBook() }
    // Left is the only way into the rail, and Back is the only way back up to it: while this is
    // false the rail's items cannot be focused at all (see PersonalizeRail). The panel opens with
    // the rail holding the cursor — 壁纸 first, as the owner asked: "刚进入个性化菜单，光标是落在
    // 【壁纸】", and the rows take it only when Right comes out of the rail.
    var railUp by remember { mutableStateOf(false) }
    LaunchedEffect(visible) { railUp = visible }
    val languageChip = remember { FocusRequester() }
    val cityChip = remember { FocusRequester() }
    val citiesChip = remember { FocusRequester() }
    val citiesFirst = remember { FocusRequester() }
    // The phone's code for the weather section, made when that page opens.
    LaunchedEffect(citiesUp, phoneUrl) {
        if (citiesUp && weatherQr == null) {
            weatherQr = phoneUrl?.let { url ->
                withContext(Dispatchers.Default) { runCatching { PhoneServer.qr("$url#weather").asImageBitmap() }.getOrNull() }
            }
        }
    }
    LaunchedEffect(languagePicker, citiesUp) {
        if (languagePicker || citiesUp || pickerWas == null) return@LaunchedEffect
        val back = when (pickerWas) {
            "cities" -> citiesChip
            else -> firstRow
        }
        pickerWas = null
        // The panel leaves over 150 ms and holds the cursor while it does; the chip's grab is
        // retried over many frames, until it takes (or nearly a second is spent in vain).
        repeat(60) {
            withFrameNanos { }
            if (runCatching { back.requestFocus() }.isSuccess) return@LaunchedEffect
        }
    }

    // The sheet's own background is a deep translucent tint (1.96), not the frosted picture it
    // was through 1.95: the blur needed the film's frames to chase (sampling, fading, an ambient
    // stand-in while a new film loaded) and still read as an opaque slab. A tint over the wallpaper
    // — which the strip below draws behind the sheet — shows the picture through, keeps the rows
    // readable, and has nothing to wait for.
    // The towns take turns here as they do on Home: the panel is open a while, and its weather row
    // was showing the located town whatever Home had turned to (the owner, 1.74). Only while the
    // panel is up — a hidden sheet ticking them too meant a turn every five seconds (1.83).
    WeatherTurns(Weather.rotating && visible)

    // Back is one level up, not out: from the rows it returns to the rail, and only from the rail
    // does it leave the panel (the owner's third rule, 2.22). The pickers below register theirs
    // later, so theirs is the one that answers while one is open.
    BackHandler(enabled = visible) { if (railUp) onDismiss() else railUp = true }

    // The phone page listens all along (PhoneServer.listen); the address is read again each time,
    // as the TV's may have changed. A TV waking from an update or standby may not have its Wi-Fi
    // yet: keep trying while the sheet is open, so the code appears the moment the network does.
    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        while (true) {
            val url = withContext(Dispatchers.IO) { PhoneServer.start(context) }
            phoneUrl = url
            // The code lands on the photo upload, the thing people open it for from here; the plain
            // address (typed into a computer) stays without it.
            qr = url?.let { withContext(Dispatchers.Default) { PhoneServer.qr("$it#upload").asImageBitmap() } }
            if (url != null) break
            delay(3_000)
        }
    }

    val shown = remember { MutableTransitionState(false) }
    shown.targetState = visible
    val settled = shown.isIdle && shown.currentState
    LaunchedEffect(settled) { onSettled(settled) }

    AnimatedVisibility(visible = visible, enter = fadeIn(tween(220, easing = Motion.EaseOut)), exit = fadeOut(tween(180, easing = Motion.EaseOut)), modifier = Modifier.fillMaxSize()) {
        // A tap above the sheet closes it, as Back does. No dim behind: the wallpaper above the
        // sheet stays as it is, and the half-black band it drew over the sheet's head read as a
        // strip of another material on top of the panel (the owner, 1.74).
        Box(Modifier.fillMaxSize().dismissOnTap(onDismiss))
    }

    // The wallpaper itself, under the sheet. The sheet is the dock's glass now (translucent), so
    // this is what lies behind it: the wallpaper as it is — the stopped frame, else the film's
    // latest frosted frame — behind the whole sheet, corners' notches included. Once it settles
    // Home draws nothing under it (SheetCovers); films, videos and inputs show through surfaces
    // of their own (1.88).
    // A picker over the sheet frosts the whole screen instead (2.15): the wallpaper blurred small
    // and shaded, exactly the picture behind Hidden Apps, so the panel reads as laid on Home
    // rather than on a black pane — the owner's reference is that sheet, not a dark scrim.
    val frostedUp by animateFloatAsState(
        if (pickerUp) 1f else 0f,
        tween(300, easing = Motion.EaseOut),
        label = "sheet-frost",
    )
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(220, easing = Motion.EaseOut)), exit = fadeOut(tween(180, easing = Motion.EaseOut)), modifier = Modifier.fillMaxSize()) {
        val wp = Wallpapers.resolve()
        val still = Wallpapers.backdrop
        if (wp != null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                // Full screen, as Home draws it: the strip the sheet stands on is the picture
                // continued, so the sheet's rounded corners lie over wallpaper and nothing else —
                // a strip of its own, cropped anew to its own size, met the picture above the
                // sheet at a seam, which is the corner the owner keeps seeing (1.100).
                val standIn = still ?: Wallpapers.filmFrost ?: Wallpapers.frosted
                if (standIn != null) {
                    Image(
                        standIn, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 1f - frostedUp },
                    )
                }
                if (frostedUp > 0.001f) {
                    val frosted = Wallpapers.frosted
                    if (frosted != null) {
                        Image(
                            frosted, null, contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low,
                            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = frostedUp },
                        )
                        // The same shade the grid puts on it (HomeChrome's GRID_SHADE): blurred and
                        // dark, the panels over it keep their contrast on a bright picture.
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f * frostedUp)))
                    } else {
                        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f * frostedUp)))
                    }
                }
            }
        }
    }

    // The sheet as it opens, or (takeFocus false) drawn once nearly clear for the warm-up.
    val sheet: @Composable (takeFocus: Boolean) -> Unit = { takeFocus ->
        CompositionLocalProvider(LocalRowBook provides book) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(SheetHeight)
                .consumeTaps()
                // The wallpaper behind the sheet, blurred and opaque inside its outline: what is
                // under the panel reads as colour and shape only, and no window black can show at
                // its corners (the owner, 1.83).
                .focusProperties { if (languagePicker || citiesUp) enter = { FocusRequester.Cancel } }
                // The dock's own material, edge and all (2.00), a shade deeper (2.01): the same
                // glass, the same lit rim, the same rounded corners, with the veil that keeps the
                // rows readable on a bright picture — the owner wants the contrast high.
                .liquidGlass(SheetCorner, bottomCorners = false, deeper = true)
                .padding(start = 40.dp, end = 32.dp, top = 24.dp),
        ) {
            val scope = rememberCoroutineScope()
            // Six sections, one at a time behind the rail on the left, rather than every setting in
            // one column: the canvas is 540 dp tall and the sheet 360, so all of Home's settings
            // came to three or four screens of scrolling (the owner, 2.20). A section is one screen,
            // and a row holds two of the shorter settings side by side.
            var tab by remember { mutableStateOf(PersonalizeTab.Wallpaper) }
            // Which card the cursor is standing on in the wallpaper row. The film's source row
            // belongs to the film card and nothing else: stepping right onto 每日照片 takes it
            // away at once, and stepping back onto 航拍 brings it back (the owner, 2.24). Null
            // until a card has taken the cursor, where the picture in use decides.
            var focusedWallpaper by remember { mutableStateOf<Wallpaper?>(null) }
            // The feedback log's press: on its way, and what came of the last one.
            var sending by remember { mutableStateOf(false) }
            var outcome by remember { mutableStateOf<UsageReport.Sent?>(null) }
            val scroll = rememberScrollState()
            // A section opens at its top: a scroll left over from a long one (the towns) put the
            // next one halfway down. Walking the rail also forgets where the cursor sat in the
            // section it left, so coming back by Up and Down lands on that section's first row.
            LaunchedEffect(tab) {
                scroll.scrollTo(0)
                book.last = null
                // A section opens at its top, so its cards have no cursor yet either: the film's
                // source row would otherwise stay hidden from the section the cursor last stood in.
                focusedWallpaper = null
            }

            PersonalizeRail(
                tab, railUp,
                onSelect = { tab = it },
                onLost = { railUp = false },
                onLeaveRight = {
                    // Out of the rail and into the rows: the row the cursor was in last takes it,
                    // and only if there is none does the section's first row. Walking the rail's
                    // own items forgets that row (LaunchedEffect(tab) below), so another section
                    // always starts at its top.
                    val remembered = book.last?.let { book.requesters[it] }
                    val took = (remembered != null && runCatching { remembered.requestFocus() }.isSuccess) ||
                        runCatching { firstRow.requestFocus() }.isSuccess ||
                        focusManager.moveFocus(FocusDirection.Right)
                    if (took) railUp = false
                },
            )
            Spacer(Modifier.width(18.dp))
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    // Left off the rows goes to the rail — and only Left does. Up and Down stay in
                    // the section even at its last row, where the search used to fall into the rail
                    // and carry the owner out of the page he had just reached the end of (2.22).
                    // A control that reads Left itself (the minutes, a picker, the cards) takes the
                    // key first, so this only fires where Left had nothing left to do.
                    .onKeyEvent { e ->
                        if (!railUp && e.type == KeyEventType.KeyDown && e.key == Key.DirectionLeft) {
                            railUp = true
                            true
                        } else {
                            false
                        }
                    }
                    // Back in the rows: the rail closes behind the cursor. A row taking focus is a
                    // positive sign, unlike the rail's own focus going quiet for a frame.
                    .onFocusChanged { if (it.hasFocus) railUp = false },
            ) {
                // The section's name stays put while its rows scroll under it: a long section (six
                // rows of settings) scrolled its own title off the top, which read as a broken pane.
                BasicText(stringResource(tab.label), style = Type.LargeTitle)
                Spacer(Modifier.height(10.dp))
                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        // Composited offscreen so the rows can be erased with DstIn below.
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            // More below: the last rows dissolve into the glass rather than being
                            // covered by a band. Nothing is drawn on top, so there is no edge and
                            // no block to see under the last card (the owner, 2.22).
                            if (scroll.canScrollForward) {
                                val foot = 34.dp.toPx()
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        0f to Color.White,
                                        1f to Color.Transparent,
                                        startY = size.height - foot,
                                        endY = size.height,
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                            }
                        },
                ) {
                    val reducedMotion = LocalReducedMotion.current
                    Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                        AnimatedContent(
                            targetState = tab,
                            transitionSpec = {
                                if (reducedMotion) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    fadeIn(tween(110, easing = Motion.EaseOut)) togetherWith
                                        fadeOut(tween(80, easing = Motion.EaseOut))
                                }
                            },
                            label = "personalize-tab",
                        ) { activeTab ->
                            Column(Modifier.fillMaxWidth()) {
                        when (activeTab) {
                            // The picture behind everything, then which shelf of films it comes from.
                            PersonalizeTab.Wallpaper -> {
                                // The rail holds the cursor when the panel opens, so the cards do
                                // not grab it; Right out of 壁纸 hands it to the first card.
                                WallpaperRows(false, focusRequester = firstRow, onCard = { focusedWallpaper = it })
                                Spacer(Modifier.height(10.dp))
                                // Only under the film card: a second-level choice of the film has
                                // no business standing under a static picture, where picking it did
                                // nothing (the owner, 1.94). Which card the cursor is on decides, so
                                // the row goes the moment the cursor leaves 航拍 for 每日照片 and
                                // comes back with it (2.24); with no cursor yet, the picture in use
                                // decides, so the section never opens without the row it used to keep.
                                val underHLine = (focusedWallpaper ?: Wallpapers.resolve())?.kind == WallpaperKind.Live
                                if (underHLine && HLineFilms.KINDS.size > 1) Group { note ->
                                    Choices(
                                        R.string.st_films_kind, null, note,
                                        listOf(
                                            "space" to R.string.st_films_space,
                                            "cities" to R.string.st_films_cities,
                                            "underwater" to R.string.st_films_underwater,
                                        ),
                                        HLineSettings.filmKind, HLineSettings::chooseFilmKind, first = true,
                                        // The kinds belong to the film card above them: Up goes back
                                        // to it, then Down returns here with the cursor where it was
                                        // (the owner, 2.23).
                                        up = { runCatching { firstRow.requestFocus() } },
                                    )
                                }
                                // Only for the owner's videos: whether keys stop them. The ambient films always move.
                                if (Wallpapers.isVideo()) Group { note ->
                                    Choices(
                                        R.string.st_play, stringResource(R.string.st_play_hint), note,
                                        listOf(false to R.string.st_play_still, true to R.string.st_play_always),
                                        HLineSettings.wallpaperAlwaysMoves, HLineSettings::chooseWallpaperAlwaysMoves, first = true,
                                    )
                                }
                            }

                            // What is on Home and where: the rows, the grid, the names, the plate, the
                            // peek and the apps taken off it — one setting to a row. Side by side, the
                            // two halves left ~235 dp for a name and its control, and a longer name in a
                            // longer language (「下一排预览」, 表示行数, «Contrôle parental») ran out of
                            // room and was cut with an ellipsis (the owner, 2.21).
                            PersonalizeTab.Layout -> Group { note ->
                                SettingRow(R.string.st_layout, stringResource(R.string.st_home_layout_hint), note, first = true) {
                                    Picker(
                                        listOf(true to R.string.st_home_one_row, false to R.string.st_home_standard),
                                        HLineSettings.oneRowHome, HLineSettings::chooseOneRowHome, firstRow,
                                    )
                                }
                                SettingRow(R.string.st_columns, stringResource(R.string.st_columns_hint), note) {
                                    Picker(
                                        HLineSettings.HOME_COLUMNS.map { it to it.toString() },
                                        HLineSettings.homeColumns, HLineSettings::chooseHomeColumns,
                                    )
                                }
                                SettingRow(R.string.st_names, stringResource(R.string.st_names_hint), note) {
                                    Picker(
                                        listOf(false to R.string.st_names_focused, true to R.string.st_names_all),
                                        HLineSettings.showAllNames, HLineSettings::chooseShowAllNames,
                                    )
                                }
                                SettingRow(R.string.st_plate, stringResource(R.string.st_plate_hint), note) {
                                    Picker(
                                        listOf(true to R.string.st_plate_glass, false to R.string.st_plate_none),
                                        HLineSettings.homePlate, HLineSettings::chooseHomePlate,
                                    )
                                }
                                // Two rows show the second row whole; only one row has a peek to hide.
                                if (HLineSettings.oneRowHome) SettingRow(R.string.st_peek, stringResource(R.string.st_peek_hint), note) {
                                    Picker(
                                        listOf(true to R.string.st_peek_show, false to R.string.st_peek_hide),
                                        HLineSettings.peekNextRow, HLineSettings::choosePeekNextRow,
                                    )
                                }
                                SettingRow(R.string.st_hidden_apps, stringResource(R.string.st_hidden_apps_hint), note) {
                                    HiddenAppsChip(hiddenCount, onHiddenApps)
                                }
                            }

                            // What replaces Home when it sits idle, and how long it waits.
                            PersonalizeTab.Saver -> {
                                Group { note ->
                                    SettingRow(
                                        R.string.ss_kind,
                                        when {
                                            Wallpapers.screensaver == ScreensaverMode.Videos -> stringResource(R.string.ss_videos_hint)
                                            Wallpapers.screensaver == ScreensaverMode.System -> stringResource(R.string.ss_system_hint)
                                            Wallpapers.screensaverFollows -> stringResource(R.string.ss_follow_hint)
                                            HLineSettings.backStartsScreensaver -> stringResource(R.string.ss_back_hint)
                                            else -> null
                                        },
                                        note, first = true,
                                    ) { ScreensaverChoice(firstRow) }
                                    SettingRow(R.string.ss_start, null, note) {
                                        ScreensaverStartButton(onStartScreensaver)
                                    }
                                    // Only the qualities this TV can play; a 1080p-only TV has nothing to choose.
                                    val qualities = remember { HLineFormats.supported(context) }
                                    if (qualities.size > 1) SettingRow(R.string.ss_quality, stringResource(R.string.ss_quality_hint), note) {
                                        Picker(
                                            listOf(HLineQuality.Auto to R.string.ss_quality_auto, HLineQuality.Hd to R.string.ss_quality_hd) +
                                                listOf(HLineQuality.Uhd to R.string.ss_quality_uhd, HLineQuality.DolbyVision to R.string.ss_quality_dv)
                                                    .filter { it.first in qualities },
                                            HLineSettings.filmQuality, HLineSettings::chooseFilmQuality,
                                        )
                                    }
                                    // The firmware's screensaver starts on the firmware's timer: HLine's
                                    // delay did nothing there, and Xiaomi's 1 minute came before the 5
                                    // chosen (issue #675).
                                    if (Wallpapers.screensaver == ScreensaverMode.System) SettingRow(R.string.ss_delay, null, note) {
                                        val delay = remember { SystemScreensaver.firmwareDelayMs(context) }
                                        BasicText(
                                            when {
                                                delay == null -> stringResource(R.string.ss_delay_system)
                                                delay == 0L -> stringResource(R.string.ss_delay_system_off)
                                                else -> stringResource(R.string.ss_delay_system_minutes, ((delay + 30_000) / 60_000).coerceAtLeast(1).toInt())
                                            },
                                            style = Type.Body.copy(color = Palette.SecondaryLabel),
                                            modifier = Modifier.padding(end = 8.dp),
                                        )
                                    } else SettingRow(R.string.ss_delay, null, note) {
                                        // One minute at a time from 2 to 20, with 从不 at the end of the
                                        // same line: five fixed delays in one capsule pushed the row
                                        // wider than the section, and the label beside it was cut (2.23).
                                        Minutes(
                                            HLineSettings.screensaverMinutes,
                                            HLineSettings.SCREENSAVER_MINUTES,
                                            HLineSettings::chooseScreensaverMinutes,
                                            never = { HLineSettings.chooseScreensaverMinutes(HLineSettings.NEVER) },
                                        )
                                    }
                                    // The clock screensaver is its clock, and the others show none.
                                    val showClock = Wallpapers.screensaver == ScreensaverMode.Films || Wallpapers.screensaver == ScreensaverMode.Photos || Wallpapers.screensaver == ScreensaverMode.Cosmos
                                    SettingRow(R.string.ss_back, stringResource(R.string.ss_back_choice_hint), note) {
                                        SwitchPill(HLineSettings.backStartsScreensaver, choose = HLineSettings::chooseBackStartsScreensaver)
                                    }
                                    if (showClock) SettingRow(R.string.ss_show_time, stringResource(R.string.ss_show_time_hint), note) {
                                        SwitchPill(HLineSettings.screensaverClock, choose = HLineSettings::chooseScreensaverClock)
                                    }
                                }
                            }

                            // Two groups, not one list: the weather and the clock are two things that
                            // happen to share the top of Home, and a row of weather settings under a
                            // row of clock settings was one section reading as another (the owner,
                            // 2.23). The towns the weather is read for open from the weather's own
                            // row — a page of weather settings beside the page of weather settings
                            // was the rail's fifth item, and is gone.
                            PersonalizeTab.Top -> {
                                GroupLabel(stringResource(R.string.st_group_weather))
                                Group { note ->
                                    SettingRow(
                                        R.string.wp_weather,
                                        stringResource(if (HLineSettings.showWeather) R.string.st_weather_size_hint else R.string.st_weather_off_hint),
                                        note, first = true,
                                    ) { WeatherSize(firstRow) }
                                    // Where it is only while there is one: a side for a block that is
                                    // not on screen asked a question with no answer.
                                    if (HLineSettings.showWeather) {
                                        SettingRow(R.string.st_weather_place, stringResource(R.string.st_weather_place_hint), note) {
                                            Picker(
                                                listOf(false to R.string.st_clock_left, true to R.string.st_clock_right),
                                                HLineSettings.weatherRight, HLineSettings::chooseWeatherRight,
                                            )
                                        }
                                        // The place the weather stands for and its reading now, said
                                        // in the row's own line — the button beside it does one
                                        // thing only, add a town, and says so (the owner, 11-03).
                                        val reading = Weather.slots.firstOrNull { it.located }?.let { slot ->
                                            val here = Weather.placeName(slot, appLocale().language)
                                            val temp = slot.now?.celsius?.let { tempText(it) }
                                            if (here == null) null else if (temp != null) "$here $temp" else here
                                        }
                                        SettingRow(
                                            R.string.st_cities_title,
                                            reading ?: stringResource(R.string.st_cities_entry_hint),
                                            note,
                                        ) {
                                            ActionChip(
                                                stringResource(R.string.st_cities_add),
                                                Glyph.ChevronRight,
                                                focusRequester = citiesChip,
                                            ) {
                                                pickerWas = "cities"
                                                citiesUp = true
                                            }
                                        }
                                        SettingRow(R.string.st_air, null, note) {
                                            SwitchPill(HLineSettings.showAqi, choose = HLineSettings::chooseShowAqi)
                                        }
                                        SettingRow(R.string.st_humidity, null, note) {
                                            SwitchPill(HLineSettings.showHumidity, choose = HLineSettings::chooseShowHumidity)
                                        }
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                GroupLabel(stringResource(R.string.st_group_clock))
                                Group { note ->
                                    // The clock, given the same three answers as the weather: it had
                                    // a size and no way to turn it off, which the owner read as an
                                    // oversight rather than a decision (2.23).
                                    SettingRow(R.string.st_clock_size, stringResource(R.string.st_clock_size_hint), note, first = true) {
                                        ClockSize()
                                    }
                                    if (HLineSettings.showClock) SettingRow(R.string.st_clock_place, stringResource(R.string.st_clock_hint), note) {
                                        Picker(
                                            listOf(false to R.string.st_clock_left, true to R.string.st_clock_right),
                                            HLineSettings.clockRight, HLineSettings::chooseClockRight,
                                        )
                                    }
                                    // 1.65: three answers — follow the TV's region, or fix one.
                                    SettingRow(R.string.st_clock_hours, stringResource(R.string.st_clock_hours_hint), note) {
                                        Picker(
                                            listOf(
                                                null to R.string.st_clock_hours_auto,
                                                true to R.string.st_clock_hours_24,
                                                false to R.string.st_clock_hours_12,
                                            ),
                                            HLineSettings.clock24Hour,
                                            HLineSettings::chooseClock24Hour,
                                        )
                                    }
                                    SettingRow(R.string.st_temp_unit, stringResource(R.string.st_temp_unit_hint), note) {
                                        Picker(
                                            listOf(false to R.string.st_temp_c, true to R.string.st_temp_f),
                                            HLineSettings.tempFahrenheit,
                                            HLineSettings::chooseTempFahrenheit,
                                        )
                                    }
                                }
                            }

                            // Everything about the app itself rather than about Home: its language and
                            // sounds, its pin, and the two rows a reporter is asked for — the anonymous
                            // count and the log to send.
                            PersonalizeTab.General -> {
                                Group(stringResource(R.string.st_language_hint)) { note ->
                                    // The language on a row of its own, at the top: it is the one setting a
                                    // reader who cannot read the rest comes looking for (the owner, 2.21).
                                    SettingRow(R.string.st_language, stringResource(R.string.st_language_hint), note, first = true) {
                                        ActionChip(
                                            languageName(HLineSettings.language), Glyph.ChevronRight,
                                            focusRequester = firstRow,
                                            onClick = {
                                                pickerWas = "language"
                                                languagePicker = true
                                            },
                                        )
                                    }
                                    SettingRow(
                                        R.string.st_sounds,
                                        stringResource(if (HLineSettings.uiSounds == UiSounds.Tv) R.string.st_sounds_hint else R.string.st_sounds_off_hint),
                                        note,
                                    ) {
                                        SwitchPill(HLineSettings.uiSounds == UiSounds.Tv) { on -> HLineSettings.chooseUiSounds(if (on) UiSounds.Tv else UiSounds.Off) }
                                    }
                                    SettingRow(
                                        R.string.st_effects,
                                        stringResource(
                                            if (HLineSettings.effects == Effects.Auto && HLineSettings.lowEnd) R.string.st_effects_auto_lite_hint
                                            else R.string.st_effects_hint,
                                        ),
                                        note,
                                    ) {
                                        Picker(
                                            listOf(Effects.Auto to R.string.st_effects_auto, Effects.Full to R.string.st_effects_full, Effects.Lite to R.string.st_effects_lite),
                                            HLineSettings.effects, HLineSettings::chooseEffects,
                                        )
                                    }
                                    SettingRow(R.string.st_pin, stringResource(R.string.st_pin_hint), note) {
                                        // One capsule, as every other switch in the panel: 关 / 开, the
                                        // cursor on one of them, OK to commit (the owner, 2.23).
                                        SwitchPill(
                                            HLineSettings.pinSet == true,
                                            choose = { on -> if (HLineSettings.pinSet != on) onPin(on) },
                                        )
                                    }
                                    // The TV's own sleep: what the desktop does with the remote
                                    // untouched, not what it shows — so it sits here with the rest of the
                                    // box's behaviour rather than under the screensaver (2.20).
                                    SettingRow(R.string.st_standby, stringResource(R.string.st_standby_hint), note) {
                                        Minutes(
                                            HLineSettings.standbyMinutes, HLineSettings.STANDBY_MINUTES,
                                            HLineSettings::chooseStandbyMinutes,
                                        )
                                    }
                                }
                            }

                            // The build this TV runs, and the two ways to have a word with the
                            // developer about it: look for a newer one, or send the log when the one
                            // it runs misbehaves. One section, because all three answer the same
                            // question — what am I running, and how do I tell you about it — and two
                            // items in the rail for one question made the rail read longer than the
                            // sheet is (the owner, 1.62).
                            PersonalizeTab.About -> {
                                Group(stringResource(R.string.st_update_hint)) { note ->
                                    SettingRow(
                                        R.string.st_update_version,
                                        stringResource(R.string.st_version_footer, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                                        note,
                                        first = true,
                                    ) {
                                        ActionChip(
                                            stringResource(R.string.st_check_update), Glyph.Download,
                                            focusRequester = firstRow,
                                            onClick = onCheckUpdate,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(12.dp))
                                // The log alone. The anonymous install count had a row and a
                                // one-time question here; the owner asked for both to go, so the
                                // row says one thing and does one thing (2.24).
                                Group(stringResource(if (UsageReport.configured) R.string.st_feedback_hint else R.string.st_feedback_off_hint)) { note ->
                                    // The log's row, and it is a button whatever the build: 「上传」 on
                                    // the right, and pressing it uploads at once. A build with no
                                    // address says so under the row rather than replacing the button
                                    // with a word the owner could not read as a control (2.23). The
                                    // cursor opens on the row above (the version), so this one is
                                    // reached with Down rather than taken on the way in (1.62).
                                    SettingRow(
                                        R.string.st_feedback,
                                        stringResource(
                                            when (outcome) {
                                                is UsageReport.Sent.Ok -> R.string.st_feedback_sent_hint
                                                is UsageReport.Sent.Failed -> R.string.st_feedback_failed_hint
                                                is UsageReport.Sent.Off -> R.string.st_feedback_off_hint
                                                else -> if (UsageReport.configured) R.string.st_feedback_hint else R.string.st_feedback_off_hint
                                            },
                                        ),
                                        note,
                                        first = true,
                                    ) {
                                        FeedbackChip(sending, outcome) {
                                            if (sending) return@FeedbackChip
                                            sending = true
                                            // The diagnostics and the log take a moment to gather and a
                                            // moment more to go: off the main thread, and the row says
                                            // what became of it.
                                            scope.launch {
                                                val sent = withContext(Dispatchers.IO) { UsageReport.upload(context) }
                                                sending = false
                                                outcome = sent
                                            }
                                        }
                                    }
                                }
                                // Where the air's figures come from: the station network is free to
                                // use and asks for the credit, so it is on the page that says what
                                // this app is (the owner, 1.62).
                                Spacer(Modifier.height(10.dp))
                                BasicText(
                                    stringResource(R.string.st_air_source),
                                    style = Type.Caption.copy(color = Palette.SecondaryLabel),
                                    modifier = Modifier.padding(start = 20.dp, end = 16.dp),
                                )
                            }
                        }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                    }
                    // No block at the foot of the list: a dark band laid over the rows read as a
                    // black bar hanging under the last card, its lower edge a hard line where the
                    // band stopped (the owner, 2.22). The content itself is erased instead — a
                    // gradient that takes the rows' alpha to nothing, so the glass behind shows
                    // through and there is no edge to see.
                }
                // The version on the sheet's last line, whatever the section: the one thing a
                // reporter is always asked for (the owner, 2.20).
                VersionLine()
            }
            Spacer(Modifier.width(20.dp))
            PhoneCard(phoneUrl, qr)
        }
        }
    }

    // HLine's language: five to choose from beside Follow TV, applied at once (the activity is
    // rebuilt, as every string and date in it was resolved with the old one). Declared after the
    // sheet's Box below: Compose paints late declarations on top, and these were painted under the
    // sheet — two glass panels interleaved, each showing through the other (the owner, 1.74).

    // A picker laid over the sheet: the sheet itself goes (2.15), leaving one panel on the frosted
    // screen — the hidden apps' arrangement, which the owner pointed at as the one to copy. It
    // was dimmed to a fifth through 2.14, and the panel then read as two glass panes interleaved
    // over a dark pane.
    val sheetDim by animateFloatAsState(
        if (pickerUp) 0f else 1f,
        tween(200, easing = Motion.EaseOut),
        label = "sheet-dim",
    )

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        // The first opening composed the sheet and gave the GPU its pictures, glyphs and shaders
        // for the first time: frames of 250 and 316 ms, 1.16 s for the slide-in, against about
        // 140 ms at worst on later openings (Xiaomi MiTV-MFTR0). Drawn once at 1% while Home is
        // idle, without focus (HomeScreen, as Control Center), the first opening is like the next.
        if (warm && !visible) Box(Modifier.graphicsLayer { alpha = 0.01f }) { sheet(false) }
        AnimatedVisibility(
            visibleState = shown,
            enter = fadeIn(tween(200, easing = Motion.EaseOut)) + slideInVertically(tween(380, easing = Motion.Drawer)) { it / 3 },
            exit = fadeOut(tween(160, easing = Motion.EaseOut)) + slideOutVertically(tween(200, easing = Motion.EaseOut)) { it / 4 },
        ) {
            // Alpha without an offscreen buffer, as the clock's aside line: a buffer here is the
            // whole sheet, and it would be made and thrown away on every step of the dim.
            Box(
                Modifier.graphicsLayer {
                    alpha = sheetDim
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                },
            ) { sheet(true) }
        }
    }

    // The pickers, last so they paint over the sheet: the sheet dimmed behind (not blacked out),
    // one glass panel, the hidden apps' animation.
    PickerOverlay(
        visible = languagePicker,
        title = stringResource(R.string.st_language),
        onDismiss = { languagePicker = false },
    ) { first ->
        // Eleven languages no longer fit a panel the height of the canvas: the list scrolls, and
        // Compose brings the focused row into view as the remote walks down it.
        Column(Modifier.heightIn(max = 372.dp).verticalScroll(rememberScrollState())) {
            AppLanguage.entries.forEachIndexed { index, language ->
                PickerRow(
                    languageName(language),
                    on = HLineSettings.language == language,
                    focusRequester = if (index == 0) first else null,
                    // Tibetan and Uyghur in their own cut: the list names all the languages at
                    // once, so the two no TV has a font for must carry it themselves.
                    family = scriptFamily(language.tag),
                ) {
                    languagePicker = false
                    if (HLineSettings.language != language) {
                        HLineSettings.chooseLanguage(language)
                        (context as? Activity)?.recreate()
                    }
                }
            }
        }
    }
    // The towns the weather is read for: a page of its own, opened from the weather's row. The
    // place it reads, the towns Home turns through, and the phone's code to add one with — a city
    // is added on the phone now, where it can be typed and searched worldwide (the owner, 11-03).
    PickerOverlay(
        visible = citiesUp,
        title = stringResource(R.string.st_cities_title),
        onDismiss = { citiesUp = false },
        firstRequester = citiesFirst,
        side = { WeatherPhoneCard(phoneUrl, weatherQr) },
    ) { first ->
        val full = Weather.extras.size >= Weather.MAX_EXTRA_CITIES
        val strings = LocalContext.current
        val scope = rememberCoroutineScope()
        var locating by remember { mutableStateOf(false) }
        // What the last ask for a location found, said in the note under the group: the row is the
        // one the cursor is on, so its own note answers at once (the owner, 11-03).
        var located by remember { mutableStateOf<String?>(null) }
        Column(Modifier.heightIn(max = 404.dp).verticalScroll(rememberScrollState())) {
            Group(
                stringResource(R.string.st_cities_hint) + Weather.fetchedAtText(),
            ) { note ->
                SettingRow(R.string.wp_weather_city, null, note, first = true) { WeatherValue() }
                // The network's guess, asked for here: the TV's own fix, then the address — and
                // said out loud either way, because a TV with neither leaves the place as it was
                // (the owner, 11-03: a button that did nothing visible).
                SettingRow(R.string.st_weather_place, located, note) {
                    ActionChip(
                        if (locating) stringResource(R.string.st_cities_auto_busy) else stringResource(R.string.st_cities_auto),
                        Glyph.Place,
                        focusRequester = first,
                    ) {
                        if (locating) return@ActionChip
                        locating = true
                        located = null
                        scope.launch {
                            // The town itself shows in the row above, so the note only says the ask
                            // was answered — or that nothing answered.
                            val (how, _) = Weather.relocate()
                            locating = false
                            located = strings.getString(
                                if (how == Weather.Relocated.Nowhere) R.string.st_cities_auto_failed
                                else R.string.st_cities_auto_done
                            )
                        }
                    }
                }
                // Home takes turns through these with the located town, ten seconds each.
                Weather.extras.forEachIndexed { index, town ->
                    TownRow(
                        Weather.placeName(town, appLocale().language) ?: town.name,
                        stringResource(R.string.st_cities_hint),
                        note,
                        focusRequester = if (full && index == 0) first else null,
                    ) { Weather.removeCity(town.name) }
                }
            }
            Spacer(Modifier.height(10.dp))
            BasicText(
                stringResource(R.string.wp_weather_guessed),
                style = Type.Caption.copy(color = Palette.SecondaryLabel),
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/**
 * Every wallpaper in one row, in the order most people want them: the moving film, Bing's photo
 * of the day, the owner's own photos, then a few of the built-in pictures and "Follow App". Past
 * daily photos and the rest of the built-ins are left out unless one of them is the current
 * choice. The focused card's note is under the row, as under a group of settings.
 */
@Composable
private fun WallpaperRows(takeFocus: Boolean, focusRequester: FocusRequester? = null, onTook: () -> Unit = {}, onCard: (Wallpaper) -> Unit = {}) {
    val items = Wallpapers.items
    val selected = Wallpapers.selectedId
    val first = focusRequester ?: remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (!takeFocus) return@LaunchedEffect
        withFrameNanos { }
        if (runCatching { first.requestFocus() }.isSuccess) onTook()
    }
    val dailyTitle = stringResource(R.string.wp_daily_latest)
    val rotateTitle = stringResource(R.string.wp_photos_rotate)
    val videosTitle = stringResource(R.string.wp_videos_rotate)
    val list = remember(items, selected, dailyTitle, rotateTitle, videosTitle) {
        buildList {
            addAll(items.filter { it.kind == WallpaperKind.Live })
            // Each video on its own, and with two or more one card that plays them in turn (#762).
            val videos = items.filter { it.kind == WallpaperKind.Video && it.id != Wallpapers.VIDEOS }
            if (videos.size > 1 || selected == Wallpapers.VIDEOS) add(Wallpaper(Wallpapers.VIDEOS, WallpaperKind.Video, videosTitle))
            addAll(videos)
            if (items.any { it.kind == WallpaperKind.Daily }) add(Wallpaper(Wallpapers.LATEST_DAILY, WallpaperKind.Daily, dailyTitle))
            addAll(items.filter { it.kind == WallpaperKind.Daily && it.id == selected })
            val photos = items.filter { it.kind == WallpaperKind.Photo }
            // With two or more, one card takes turns through all of them, one a day (#27).
            if (photos.size > 1) add(Wallpaper(Wallpapers.ROTATE_PHOTOS, WallpaperKind.Photo, rotateTitle))
            addAll(photos)
            addAll(Wallpapers.offeredBuiltins)
            addAll(items.filter { it.kind == WallpaperKind.Auto })
            // HDMI and the other TV inputs are switched from Control Center's Inputs page, and
            // nowhere else. They used to be offered here too: two places to change one thing, and
            // the TvView playing behind Home kept the input's path busy so the Control Center
            // could not switch it afterwards (owner, 11-10). No Source cards in this row.
        }
    }
    var note by remember { mutableStateOf<String?>(null) }
    // A row clips to its bounds, and the focused card grows by 8% (168 dp → 181): the row used to
    // be pulled 10 dp the other way to line the cards up with the titles, which put the focused
    // 航拍 card's left edge outside the clip and cut a few pixels off it (the owner, 2.23). The row
    // now keeps its own margin, wide enough for the growth on both sides.
    LazyRow(
        modifier = Modifier.offset(x = 0.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 24.dp, top = 6.dp, bottom = 4.dp),
    ) {
        items(list, key = { it.id }) { wp ->
            val hint = wallpaperNote(wp)
            WallpaperCard(wp, if (wp === list.first()) first else null, atStart = wp === list.first()) {
                note = hint
                onCard(wp)
            }
        }
    }
    HintText(note, start = 12.dp)
}

/** What a wallpaper card is, for the note under the row; null where its picture says it all. */
@Composable
private fun wallpaperNote(wp: Wallpaper): String? = when {
    wp.kind == WallpaperKind.Live -> stringResource(R.string.wp_live)
    wp.id == Wallpapers.VIDEOS -> stringResource(R.string.wp_videos_note)
    wp.kind == WallpaperKind.Video -> stringResource(R.string.wp_video_note)
    wp.kind == WallpaperKind.Source -> stringResource(R.string.wp_source_note)
    wp.id == Wallpapers.LATEST_DAILY -> stringResource(R.string.wp_daily_note)
    wp.id == Wallpapers.ROTATE_PHOTOS -> stringResource(R.string.wp_photos_rotate_note)
    wp.kind == WallpaperKind.Photo -> stringResource(R.string.wp_photo_note)
    wp.kind == WallpaperKind.Daily -> wp.caption
    else -> null
}

@Composable
private fun WallpaperCard(wp: Wallpaper, focusRequester: FocusRequester?, atStart: Boolean, onFocused: () -> Unit) {
    val selected = Wallpapers.selectedId == wp.id
    val focusManager = LocalFocusManager.current
    val liveKindKey = if (wp.kind == WallpaperKind.Live) HLineSettings.filmKind else ""
    val thumb by produceState<ImageBitmap?>(null, wp.id, Wallpapers.items, liveKindKey) {
        value = withContext(Dispatchers.Default) { Wallpapers.thumbnail(wp.id)?.asImageBitmap() }
    }
    val book = LocalRowBook.current
    Pressable(
        onClick = { Wallpapers.select(wp.id) },
        focusRequester = focusRequester,
        focusedScale = 1.08f,
        // Left walks the row card by card — 沙丘 → 每日照片 → 航拍 — and only from the leftmost
        // card does it step out to the rail (the owner, 2.23). Walking it here rather than in the
        // section keeps the row's own order in charge of where the cursor can go. Down goes back to
        // the row the cursor was in last — the film's kinds, with the cursor still on 城市 — so
        // the pair reads as one level under the card it belongs to.
        onKey = { e ->
            when {
                e.type != KeyEventType.KeyDown -> false
                e.nativeKeyEvent.keyCode == NativeKeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (!atStart) focusManager.moveFocus(FocusDirection.Left)
                    // At the left end this is false, and the section takes the key on to the rail.
                    !atStart
                }
                e.nativeKeyEvent.keyCode == NativeKeyEvent.KEYCODE_DPAD_DOWN -> {
                    val back = book?.last?.let { book.focusOf(it) }
                    back != null && runCatching { back.requestFocus() }.isSuccess
                }
                else -> false
            }
        },
    ) { state ->
        LaunchedEffect(state.focused) { if (state.focused) onFocused() }
        Column(Modifier.width(168.dp)) {
            Box(
                Modifier
                    .size(168.dp, 94.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Palette.Fill)
                    .border(
                        if (state.focused || selected) 3.dp else 1.dp,
                        when {
                            state.focused -> Palette.Focus
                            selected -> Palette.Focus.copy(alpha = 0.55f)
                            else -> Palette.Hairline
                        },
                        RoundedCornerShape(12.dp),
                    ),
            ) {
                thumb?.let {
                    Canvas(Modifier.fillMaxSize()) {
                        drawImage(it, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium)
                    }
                }
                if (selected) {
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(7.dp).size(22.dp).clip(CircleShape).background(Palette.Focus),
                        contentAlignment = Alignment.Center,
                    ) { GlyphIcon(Glyph.Check, Palette.OnFocus, 13.dp) }
                }
                // The film wallpaper moves; its card shows the last frame it stopped on.
                if (wp.kind == WallpaperKind.Live || wp.kind == WallpaperKind.Video) {
                    GlyphIcon(Glyph.Play, Color.White, 22.dp, Modifier.align(Alignment.BottomStart).padding(7.dp))
                }
                // An input's picture cannot be copied for a card: its mark over the dark picture.
                if (wp.kind == WallpaperKind.Source) {
                    GlyphIcon(Glyph.Hdmi, Color.White, 34.dp, Modifier.align(Alignment.Center))
                }
            }
            Spacer(Modifier.height(6.dp))
            BasicText(
                wp.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = Type.Caption.copy(color = if (state.focused) Palette.Label else Palette.SecondaryLabel),
            )
        }
    }
}

/**
 * The sheet's sections, in the order a home is set up: the picture, the layout over it, the two
 * modules at the top, what replaces it when idle, the towns the weather turns through, the app's own
 * settings — language, sounds, pin — and last what the app is and how to talk to its developer: the
 * version, a look for a newer one, and the log to send when something goes wrong.
 * One at a time behind the rail, so each opens on one screen instead of four (the owner, 2.20).
 */
private enum class PersonalizeTab(val label: Int, val glyph: Glyph) {
    Wallpaper(R.string.wp_wallpaper, Glyph.Photo),
    Layout(R.string.st_home_layout, Glyph.Move),
    Top(R.string.st_tab_top, Glyph.CloudSun),
    Saver(R.string.wp_screensaver, Glyph.Moon),
    General(R.string.st_tab_general, Glyph.Gear),
    // Last, and on its own: the version, the press that looks for a newer one, and the log to send
    // when the one it runs misbehaves — the three things that leave the box. It had two rail items
    // for one question (the owner, 1.62).
    About(R.string.st_tab_about, Glyph.Info),
}

/**
 * The sections down the sheet's left edge, as the settings on Apple TV have them: the panel beside
 * the rail is that one section, and the rail stays put, so the sheet never becomes a long column.
 *
 * The rail can only be *reached* with Left (`awake`); it does not take focus on its own. That is
 * what stops two faults the owner hit in 2.22: coming back from a sub-page, Compose handed focus
 * to whichever item lay nearest the card it had been on, and that item opened its section (backing
 * out of 壁纸 landed on 天气与时钟); and walking off the bottom of a section dropped into the rail,
 * which is a jump out of the page the owner had reached the end of. Neither can happen to an item
 * that cannot be focused.
 */
@Composable
private fun PersonalizeRail(
    selected: PersonalizeTab,
    awake: Boolean,
    onSelect: (PersonalizeTab) -> Unit,
    onLost: () -> Unit,
    onLeaveRight: () -> Unit,
) {
    // `onLost` fires once if the rail cannot take the remote after all (the rows had nothing to
    // give it), so Left can be tried again. It is *not* wired to the rail column's focus: focus
    // moving from one item to the next leaves the column without focus for a frame, and closing
    // the rail on that frame is what made Up and Down dead inside it (the owner, 2.22).
    val requesters = remember { PersonalizeTab.entries.associateWith { FocusRequester() } }
    // Left from the rows asks for the rail; the items become focusable a frame later, so the take
    // is retried until it lands (as the pickers' chips do).
    LaunchedEffect(awake) {
        if (!awake) return@LaunchedEffect
        repeat(12) {
            withFrameNanos { }
            if (runCatching { requesters.getValue(selected).requestFocus() }.isSuccess) return@LaunchedEffect
        }
        onLost()
    }
    Column(
        Modifier
            .width(164.dp)
            .padding(top = 2.dp)
            .onKeyEvent { e ->
                // Right out of the rail: the section's first row takes the cursor.
                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight) {
                    onLeaveRight()
                    true
                } else {
                    false
                }
            },
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        PersonalizeTab.entries.forEach { tab ->
            RailItem(
                tab = tab,
                selected = tab == selected,
                focusRequester = requesters.getValue(tab),
                awake = awake,
                onSelect = { onSelect(tab) },
            )
        }
    }
}

@Composable
private fun RailItem(
    tab: PersonalizeTab,
    selected: Boolean,
    focusRequester: FocusRequester,
    awake: Boolean,
    onSelect: () -> Unit,
) {
    Pressable(
        onClick = onSelect,
        focusRequester = focusRequester,
        focusedScale = 1.03f,
        // Not a candidate for the focus search until Left has asked for the rail: that keeps Up
        // and Down inside the rows, and keeps a hand-back from landing here.
        modifier = Modifier.focusProperties { canFocus = awake },
    ) { state ->
        // Walking onto a section opens it, as the tab bars on Apple TV do: up and down walk the
        // sections and the panel follows, with no select needed; OK does the same for a remote
        // whose owner expects it.
        LaunchedEffect(state.focused) { if (state.focused && !selected) onSelect() }
        val bg by animateColorAsState(
            when {
                state.focused -> Palette.Focus
                selected -> Palette.FillStrong
                else -> Color.Transparent
            },
            tween(150, easing = Motion.EaseOut), label = "rail-bg",
        )
        val fg = when {
            state.focused -> Palette.OnFocus
            selected -> Palette.Label
            else -> Palette.SecondaryLabel
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(bg)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlyphIcon(tab.glyph, fg, 15.dp)
            BasicText(stringResource(tab.label), style = MenuRail.copy(color = fg), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * The sheet's last line: which build this TV runs. Whatever section is open, it is the one thing a
 * reporter is always asked for, so it never scrolls away (the owner, 2.20).
 */
@Composable
private fun VersionLine() {
    BasicText(
        stringResource(R.string.st_version_footer, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
        style = Type.Caption.copy(color = Palette.TertiaryLabel),
        // 14 dp off the sheet's edge: at 2 dp the line sat against the bottom of the screen, and
        // most TVs crop a few dp there anyway (overscan).
        modifier = Modifier.padding(start = 4.dp, top = 4.dp, bottom = 8.dp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * The feedback row's button, half a row wide: it says what became of the last log — sent, or worth
 * another try — and while one is on its way it says that instead of taking a second press.
 */
@Composable
private fun FeedbackChip(sending: Boolean, outcome: UsageReport.Sent?, focusRequester: FocusRequester? = null, onSend: () -> Unit) {
    if (sending) {
        BasicText(
            stringResource(R.string.st_feedback_sending),
            style = Type.Body.copy(color = Palette.SecondaryLabel),
            modifier = Modifier.padding(end = 8.dp),
        )
        return
    }
    ActionChip(
        stringResource(
            when (outcome) {
                is UsageReport.Sent.Ok -> R.string.st_feedback_sent
                is UsageReport.Sent.Failed -> R.string.st_feedback_retry
                else -> R.string.st_feedback_send
            },
        ),
        Glyph.ChevronRight,
        focusRequester = focusRequester,
        onClick = onSend,
    )
}

/**
 * The one question HLine asks about itself, once, at the top of General: whether the anonymous
 * install line may go (system/UsageReport). It stays until it is answered — silence is not a yes —
 * and the same answer can be changed afterwards on the row below.
 */
@Composable
private fun ConsentCard(onAllow: () -> Unit, onDeny: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Palette.FillStrong)
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
    ) {
        BasicText(stringResource(R.string.st_stats_title), style = Type.Headline)
        Spacer(Modifier.height(6.dp))
        BasicText(
            stringResource(R.string.st_stats_body),
            style = Type.Caption,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Chip(stringResource(R.string.st_stats_allow), on = false) { onAllow() }
            Chip(stringResource(R.string.st_stats_deny), on = false) { onDeny() }
        }
    }
    Spacer(Modifier.height(10.dp))
}

/**
 * The one line of explanation under a card or a group of rows: two lines of room, measured in the
 * font the language actually uses. A fixed height was the bug — a line of Caption is ~16 dp in
 * Latin and ~24 dp in Japanese, Chinese and Russian, so the fixed box held two Latin lines and one
 * CJK one and cut every Japanese hint into an ellipsis (the owner, 2.22). Reading the line height
 * off the style keeps the box steady for one- and two-line hints, and lets the three-line ones
 * (ру́сский) push it open rather than lose their last line.
 */
@Composable
private fun HintText(text: String?, start: Dp, end: Dp = 0.dp) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val twoLines = with(density) {
        (measurer.measure("国", style = MenuHint, maxLines = 1, softWrap = false).size.height * 2).toDp()
    }
    Box(Modifier.heightIn(min = twoLines + 4.dp).padding(start = start, top = 4.dp, end = end)) {
        text?.let {
            BasicText(it, style = MenuHint.copy(color = Palette.TertiaryLabel), maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * A card of setting rows, as in tvOS Settings, with one note under it: the focused row's, or
 * [note] when the row has none or focus is elsewhere. The note keeps two lines of room so the
 * sheet does not shift as focus moves.
 */
@Composable
private fun Group(note: String? = null, rows: @Composable ColumnScope.(note: (String?) -> Unit) -> Unit) {
    var focusedNote by remember { mutableStateOf<String?>(null) }
    var inside by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .onFocusChanged { inside = it.hasFocus },
    ) { rows { focusedNote = it } }
    // Two lines of room, measured rather than guessed: a line of Caption is ~16 dp in Latin and
    // ~24 dp in Japanese and Russian, because a CJK or Cyrillic face carries taller metrics. A
    // fixed 40 dp held two Latin lines and one Japanese one, so the Japanese hint ended in an
    // ellipsis (the owner, 2.22). Taller hints (ру́сский runs to three lines) push the box open
    // instead of being cut.
    HintText(if (inside) focusedNote ?: note else note, start = 16.dp, end = 8.dp)
}

/** A heading over a group of rows: the weather and the clock share a section, not a list. */
@Composable
private fun GroupLabel(text: String) {
    BasicText(
        text,
        style = MenuRail.copy(color = Palette.SecondaryLabel),
        modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 4.dp),
    )
}

/** One row: the setting's name on the left, its control on the right, a hairline above all but the first. */
@Composable
private fun SettingRow(label: Int, hint: String?, note: (String?) -> Unit, first: Boolean = false, control: @Composable () -> Unit) {
    // The row's name, so the control it holds can be found again: Right out of the rail goes back
    // to the row the cursor was in, not to the top of the section (the owner, 2.23).
    val book = LocalRowBook.current
    val key = label.toString()
    if (!first) Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(1.dp).background(Palette.Hairline))
    Row(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .padding(start = 14.dp, end = 8.dp)
            .onFocusChanged {
                if (it.hasFocus) {
                    note(hint)
                    book?.last = key
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Two lines for the name: 表示行数 fits on one, but «Contrôle parental» and
        // «Родительский контроль» do not, and an ellipsis there hid what the row was (the owner,
        // 2.21). Every language the app speaks has to read whole.
        BasicText(
            stringResource(label),
            style = MenuBody,
            modifier = Modifier.weight(1f).padding(end = 10.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        CompositionLocalProvider(LocalRowKey provides key) { control() }
    }
}
/** The weather's size, and with it whether there is one: 关 / 小 / 大 in one capsule. A switch for
 *  "show weather" beside a size row asked the same question twice (the owner, 2.20). */
@Composable
private fun WeatherSize(focusRequester: FocusRequester? = null) {
    val size = when {
        !HLineSettings.showWeather -> 0
        HLineSettings.weatherLarge -> 2
        else -> 1
    }
    Picker(
        listOf(0 to R.string.st_off, 1 to R.string.st_clock_small, 2 to R.string.st_clock_large),
        size,
        focusRequester = focusRequester,
        choose = { pick ->
            HLineSettings.chooseShowWeather(pick != 0)
            if (pick != 0) HLineSettings.chooseWeatherLarge(pick == 2)
        },
    )
}

/** The clock's size, and with it whether there is one — 关 / 小 / 大, the same three answers the
 *  weather is given (the owner, 2.23: a size with no 关 read as an oversight). */
@Composable
private fun ClockSize(focusRequester: FocusRequester? = null) {
    val size = when {
        !HLineSettings.showClock -> 0
        HLineSettings.largeClock -> 2
        else -> 1
    }
    Picker(
        listOf(0 to R.string.st_off, 1 to R.string.st_clock_small, 2 to R.string.st_clock_large),
        size,
        focusRequester = focusRequester,
        choose = { pick ->
            HLineSettings.chooseShowClock(pick != 0)
            if (pick != 0) HLineSettings.chooseLargeClock(pick == 2)
        },
    )
}

/** Hidden Apps: how many there are, and the way into them. */
@Composable
private fun HiddenAppsChip(count: Int, onClick: () -> Unit) {
    ActionChip(
        if (count == 0) stringResource(R.string.st_hidden_none) else stringResource(R.string.st_hidden_count, count),
        Glyph.ChevronRight,
        onClick = onClick,
    )
}

/** A row of chips for one of a few values. */
@Composable
private fun <T> Choices(
    label: Int,
    hint: String?,
    note: (String?) -> Unit,
    options: List<Pair<T, Any>>,
    current: T,
    choose: (T) -> Unit,
    first: Boolean = false,
    focusRequester: FocusRequester? = null,
    up: (() -> Unit)? = null,
) {
    SettingRow(label, hint, note, first) { Picker(options, current, choose, focusRequester, up) }
}

/**
 * The menu's rules, as one component (the owner, 2.22):
 *
 * - Left and Right walk a row's values one at a time — they do not set anything. The cursor is a
 *   preview; OK is what commits it ("选中后，按 OK 键才会执行设置").
 * - The value already in use is skipped on the way (4 → 6 when 5 is in use, and 6 → 4 back), so
 *   the walks only cover what would change something.
 * - The ends of a row are the ends of the key: Left at the first value, or Right at the last, hands
 *   the key on. Left of the leftmost goes out to the rail; Right of the last goes to whatever the
 *   row shares its line with — 时钟 → 立即开始 on the screensaver's kind row (the owner, 2.23).
 * - The first Right from a row lands on the leftmost value that is not in use.
 */
@Composable
private fun <T> OptionRow(
    options: List<Pair<T, Any>>,
    current: T,
    choose: (T) -> Unit,
    focusRequester: FocusRequester? = null,
    chips: Boolean = false,
    /** A row that is the second level of something above it: Up goes back to that, not sideways. */
    up: (() -> Unit)? = null,
) {
    val inUse = options.indexOfFirst { it.first == current }.coerceAtLeast(0)
    val last = options.lastIndex
    // The cursor is on a value from the moment the row takes the focus: waiting for a second Right
    // first framed the whole row, which the owner called an empty stop on the way (2.23).
    fun firstStop(): Int = (0..last).firstOrNull { it != inUse } ?: 0
    var cursor by remember { mutableStateOf(firstStop()) }
    // A row keeps the value the cursor was on while the panel is open, so coming back to it from
    // another row (or from the rail) finds the cursor where it was left.
    Pressable(
        onClick = { choose(options[cursor].first) },
        focusRequester = focusRequester,
        focusedScale = 1.01f,
        onKey = { e ->
            val code = e.nativeKeyEvent.keyCode
            if (e.type != KeyEventType.KeyDown) return@Pressable false
            when (code) {
                NativeKeyEvent.KEYCODE_DPAD_RIGHT -> {
                    var i = cursor + 1
                    while (i in 0..last && i == inUse) i++
                    // Right of the last value hands the key on, to a control sharing the row.
                    if (i in 0..last) { cursor = i; true } else false
                }
                NativeKeyEvent.KEYCODE_DPAD_LEFT -> {
                    var i = cursor - 1
                    while (i in 0..last && i == inUse) i--
                    // Left of the leftmost value leaves the cursor where it was and hands the key
                    // on, which is what takes it out to the rail.
                    if (i in 0..last) { cursor = i; true } else false
                }
                // Up is one level up, not a walk of the grid: the film's kinds belong to the
                // film card above them, and Up goes there rather than to a neighbour (2.23).
                NativeKeyEvent.KEYCODE_DPAD_UP -> if (up != null) { up(); true } else false
                else -> false
            }
        },
    ) { state ->
        // The value in use changed under the cursor (OK was pressed): the cursor stays put, that is
        // the value it just chose. Nothing else is needed here.
        val track = Modifier
            .clip(RoundedCornerShape(if (chips) 22.dp else 50.dp))
            .background(if (chips) Color.Transparent else Palette.Fill)
            .then(
                // Only a row of one value has nowhere for the cursor to sit; it keeps the frame.
                if (state.focused && cursor < 0) {
                    Modifier.border(1.4.dp, Color.White.copy(alpha = 0.55f), RoundedCornerShape(if (chips) 22.dp else 50.dp))
                } else {
                    Modifier
                },
            )
            // No padding of its own: each pill keeps 3 dp of gap inside for the cursor's ring, and
            // that gap is what insets the thumb from the track's edge.
        Row(
            track,
            horizontalArrangement = Arrangement.spacedBy(if (chips) 4.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEachIndexed { index, (value, text) ->
                OptionPill(
                    label = if (text is Int) stringResource(text) else text.toString(),
                    selected = index == inUse,
                    // The cursor is remembered while the panel is open, but only the row with the
                    // focus draws it.
                    cursor = state.focused && index == cursor,
                    big = chips,
                )
            }
        }
    }
}

/** One value in an [OptionRow]: white when it is the value in use, ringed when the cursor is on it.
 *  The ring sits outside the fill with a gap, so it still reads when the cursor rests on the value
 *  that is already in use — a white pill inside a white pill, rather than white on white. */
@Composable
private fun OptionPill(label: String, selected: Boolean, cursor: Boolean, big: Boolean) {
    val bg = when {
        selected -> Palette.Focus
        cursor -> Palette.FillStrong
        big -> Palette.Fill
        else -> Color.Transparent
    }
    val fg = when {
        selected -> Palette.OnFocus
        cursor -> Palette.Label
        else -> Palette.SecondaryLabel
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .then(if (cursor) Modifier.border(1.8.dp, Color.White, RoundedCornerShape(50)) else Modifier)
            .padding(3.dp),
    ) {
        Box(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(bg)
                .height(if (big) 34.dp else 28.dp)
                .padding(horizontal = if (big) 14.dp else 13.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(label, style = MenuControl.copy(color = fg), maxLines = 1)
        }
    }
}

/** The values of a setting on their own, in one capsule whatever their number: 自动 / 1080P / 4K /
 *  4K 杜比 read as one control the cursor walks, not as four separate chips (the owner, 2.23). */
@Composable
private fun <T> Picker(
    options: List<Pair<T, Any>>,
    current: T,
    choose: (T) -> Unit,
    focusRequester: FocusRequester? = null,
    up: (() -> Unit)? = null,
) {
    OptionRow(options, current, choose, focusRequester, up = up)
}

/** 关 on the left, 开 on the right, one capsule: iOS's switch, as the owner asked (2.16). */
@Composable
private fun SwitchPill(on: Boolean, focusRequester: FocusRequester? = null, choose: (Boolean) -> Unit) {
    OptionRow(listOf(false to R.string.st_off, true to R.string.st_on), on, choose, focusRequester)
}

/**
 * A row for a number of minutes: the remote's left and right take it down and up, one minute at a
 * time, as Control Center's brightness does. Thirty minutes are too many for a row of chips, and
 * a remote has no keys to type a number on.
 */
@Composable
private fun MinutesRow(
    label: Int,
    hint: String?,
    note: (String?) -> Unit,
    minutes: Int,
    range: IntRange,
    choose: (Int) -> Unit,
) {
    SettingRow(label, hint, note, first = true) { Minutes(minutes, range, choose) }
}

/** The stepper itself: a [Pressable] whose left and right are the number, so half a row holds it. */
@Composable
private fun Minutes(minutes: Int, range: IntRange, choose: (Int) -> Unit, never: (() -> Unit)? = null) {
    // Three stops at most: − then +, and 从不 where the row offers it. The value between them is a
    // reading, not a stop — the cursor sits on the key it would press, which is what the owner
    // asked for ("光标应该也是落在 − 或者 + 上，不要全覆盖住整个", 2.23).
    val stops = if (never == null) 2 else 3
    var cursor by remember { mutableStateOf(1) }
    Pressable(
        onClick = {
            when (cursor) {
                0 -> choose((minutes - 1).coerceIn(range))
                1 -> choose((minutes + 1).coerceIn(range))
                else -> never?.invoke()
            }
        },
        focusedScale = 1.02f,
        onKey = { e ->
            if (e.type != KeyEventType.KeyDown) return@Pressable false
            when (e.nativeKeyEvent.keyCode) {
                NativeKeyEvent.KEYCODE_DPAD_RIGHT -> if (cursor < stops - 1) { cursor += 1; true } else false
                NativeKeyEvent.KEYCODE_DPAD_LEFT -> if (cursor > 0) { cursor -= 1; true } else false
                else -> false
            }
        },
    ) { state ->
        val live = state.focused
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(Palette.Fill)
                .height(34.dp)
                .padding(horizontal = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            StepKey(Glyph.Minus, live && cursor == 0, enabled = minutes > range.first)
            BasicText(
                if (minutes == HLineSettings.NEVER) "—" else stringResource(R.string.ss_minutes, minutes),
                style = MenuControl.copy(color = Palette.Label, textAlign = TextAlign.Center),
                modifier = Modifier.widthIn(min = 50.dp).padding(horizontal = 4.dp),
            )
            StepKey(Glyph.Plus, live && cursor == 1, enabled = minutes < range.last)
            if (never != null) {
                Box(
                    Modifier
                        .padding(start = 4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(when {
                            minutes == HLineSettings.NEVER -> Palette.Focus
                            live && cursor == 2 -> Palette.FillStrong
                            else -> Color.Transparent
                        })
                        .then(
                            if (live && cursor == 2) Modifier.border(1.8.dp, Color.White, RoundedCornerShape(50)) else Modifier,
                        )
                        .height(28.dp)
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        stringResource(R.string.ss_never),
                        style = MenuControl.copy(color = if (minutes == HLineSettings.NEVER) Palette.OnFocus else Palette.Label),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** − or + inside a [Minutes]: white while the cursor is on it, dim at the end of the range. */
@Composable
private fun StepKey(glyph: Glyph, cursor: Boolean, enabled: Boolean) {
    val fg = when {
        cursor -> Palette.OnFocus
        enabled -> Palette.Label
        else -> Palette.TertiaryLabel
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (cursor) Palette.Focus else Color.Transparent)
            .size(28.dp, 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        GlyphIcon(glyph, fg, 14.dp)
    }
}

/** Parental PIN on or off; either way goes through the PIN pad (issue #10). */
@Composable
private fun PinChoice(onPin: (on: Boolean) -> Unit, onFocused: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(false to R.string.st_pin_off, true to R.string.st_pin_on).forEach { (on, label) ->
            Chip(stringResource(label), on = HLineSettings.pinSet == on, onFocused = onFocused) {
                if (HLineSettings.pinSet != on) onPin(on)
            }
        }
    }
}

/**
 * The place and its reading: the located town's alone, and still — Home takes turns through the
 * towns, but this row stands for where the TV is, and it does not turn over as Home's does (the
 * owner, 1.75). The pin is the located town's; the others were put there by hand.
 */
@Composable
private fun WeatherValue() {
    val slot = Weather.slots.firstOrNull { it.located } ?: Weather.shown
    val w = slot?.now
    val place = Weather.placeName(slot, appLocale().language)
    val kind = w?.let {
        stringResource(
            when (it.kind) {
                WeatherKind.Clear -> R.string.wx_clear
                WeatherKind.PartlyCloudy -> R.string.wx_partly_cloudy
                WeatherKind.Cloudy -> R.string.wx_cloudy
                WeatherKind.Fog -> R.string.wx_fog
                WeatherKind.Rain -> R.string.wx_rain
                WeatherKind.Snow -> R.string.wx_snow
                WeatherKind.Thunder -> R.string.wx_thunder
            },
        )
    }
    Row(
        Modifier.padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
    ) {
        if (slot?.located == true) GlyphIcon(Glyph.Place, Palette.SecondaryLabel, 15.dp)
        val reading = w?.celsius?.let { tempText(it) }
        BasicText(
            if (w != null) listOfNotNull(place, reading?.let { "$it $kind" }).joinToString(" · ") else stringResource(R.string.wp_weather_none),
            style = MenuControl.copy(color = Palette.SecondaryLabel),
        )
    }
}

/** A pill to pick one of a few options: a check on the chosen one, white when focused. */
@Composable
private fun Chip(
    label: String,
    on: Boolean,
    onFocused: (() -> Unit)? = null,
    enabled: Boolean = true,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit,
) {
    Pressable(onClick = onClick, enabled = enabled, focusRequester = focusRequester, focusedScale = 1.06f) { state ->
        if (onFocused != null) LaunchedEffect(state.focused) { if (state.focused) onFocused() }
        val bg by animateColorAsState(
            when {
                state.focused -> Palette.Focus
                on -> Palette.FillStrong
                else -> Palette.Fill
            },
            tween(140, easing = Motion.EaseOut), label = "chip-bg",
        )
        val fg = if (state.focused) Palette.OnFocus else Palette.Label
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(bg).height(34.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (on) GlyphIcon(Glyph.Check, fg, 13.dp)
            BasicText(label, style = MenuControl.copy(color = fg))
        }
    }
}

/** A pill that does something rather than choosing a value: white when focused, a glyph after its label. */
@Composable
private fun ActionChip(label: String, glyph: Glyph, focusRequester: FocusRequester? = null, onClick: () -> Unit) {
    Pressable(onClick = onClick, focusRequester = focusRequester, focusedScale = 1.06f) { state ->
        val bg by animateColorAsState(if (state.focused) Palette.Focus else Palette.FillStrong, tween(140, easing = Motion.EaseOut), label = "action-bg")
        val fg = if (state.focused) Palette.OnFocus else Palette.Label
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(bg).height(34.dp).padding(start = 14.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            BasicText(label, style = MenuControl.copy(color = fg))
            GlyphIcon(glyph, fg, 16.dp)
        }
    }
}

@Composable
private fun ScreensaverChoice(focusRequester: FocusRequester? = null) {
    Picker(
        listOf(
            ScreensaverMode.Films to R.string.ss_films,
            ScreensaverMode.Photos to R.string.ss_photos,
            ScreensaverMode.Clock to R.string.ss_clock,
            ScreensaverMode.Cosmos to R.string.ss_cosmos,
        ),
        Wallpapers.screensaver, Wallpapers::chooseScreensaver, focusRequester,
    )
}

@Composable
private fun ScreensaverStartButton(onStart: () -> Unit) {
    Pressable(
        onClick = onStart,
        focusedScale = 1.06f,
    ) { state ->
        val bg by animateColorAsState(if (state.focused) Palette.Focus else Palette.FillStrong, tween(140, easing = Motion.EaseOut), label = "ss-start")
        val fg = if (state.focused) Palette.OnFocus else Palette.Label
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(bg).height(34.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GlyphIcon(Glyph.Play, fg, 13.dp)
            BasicText(stringResource(R.string.ss_start), style = MenuControl.copy(color = fg))
        }
    }
}

@Composable
private fun PhoneCard(url: String?, qr: ImageBitmap?) {
    Column(Modifier.width(180.dp).padding(top = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(144.dp).clip(RoundedCornerShape(16.dp)).background(Color.White).padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (qr != null) {
                Image(qr, contentDescription = null, contentScale = ContentScale.Fit, filterQuality = FilterQuality.None, modifier = Modifier.fillMaxSize())
            } else {
                GlyphIcon(Glyph.Offline, Color.Black.copy(alpha = 0.35f), 40.dp)
            }
        }
        Spacer(Modifier.height(14.dp))
        BasicText(stringResource(R.string.wp_phone_title), style = Type.Headline)
        Spacer(Modifier.height(4.dp))
        BasicText(
            stringResource(if (url != null) R.string.wp_phone_body else R.string.wp_phone_offline),
            style = Type.Caption.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
        )
        if (url != null) {
            Spacer(Modifier.height(6.dp))
            // The whole address, token and all, to type into a computer's browser — one line, in a
            // size that holds it: wrapped over two it read like two addresses (the owner, 11-03).
            BasicText(
                url.removePrefix("http://").removePrefix("https://").trimEnd('/'),
                style = Type.Caption.copy(color = Palette.SecondaryLabel, fontSize = 10.sp),
                maxLines = 2,
            )
        }
    }
}


/**
 * The phone's code beside the weather's towns, with what it is for: scan, search a city anywhere,
 * tap it in (the owner, 11-03). Its own words, not the setup page's.
 */
@Composable
private fun WeatherPhoneCard(url: String?, qr: ImageBitmap?) {
    Column(Modifier.width(236.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(152.dp).clip(RoundedCornerShape(18.dp)).background(Color.White).padding(11.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (qr != null) {
                Image(qr, contentDescription = null, contentScale = ContentScale.Fit, filterQuality = FilterQuality.None, modifier = Modifier.fillMaxSize())
            } else {
                GlyphIcon(Glyph.Offline, Color.Black.copy(alpha = 0.35f), 40.dp)
            }
        }
        Spacer(Modifier.height(13.dp))
        BasicText(stringResource(R.string.st_cities_phone_title), style = Type.Headline)
        Spacer(Modifier.height(5.dp))
        BasicText(
            stringResource(R.string.st_cities_phone_body),
            style = Type.Caption.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center),
        )
        if (url != null) {
            Spacer(Modifier.height(6.dp))
            BasicText(
                url.removePrefix("http://").removePrefix("https://").trimEnd('/'),
                style = Type.Caption.copy(color = Palette.SecondaryLabel, fontSize = 10.sp),
                maxLines = 2,
            )
        }
    }
}

/** HLine's languages by the names their readers know them by. */
@Composable
private fun languageName(language: AppLanguage): String = stringResource(
    when (language) {
        AppLanguage.System -> R.string.lang_system
        AppLanguage.Zh -> R.string.lang_zh
        AppLanguage.ZhTw -> R.string.lang_zhtw
        AppLanguage.En -> R.string.lang_en
        AppLanguage.Ja -> R.string.lang_ja
        AppLanguage.Ko -> R.string.lang_ko
        AppLanguage.Fr -> R.string.lang_fr
        AppLanguage.Ru -> R.string.lang_ru
        AppLanguage.Es -> R.string.lang_es
        AppLanguage.De -> R.string.lang_de
        AppLanguage.Th -> R.string.lang_th
        AppLanguage.Pt -> R.string.lang_pt
        AppLanguage.Ar -> R.string.lang_ar
    },
)

/** A town of the owner's in the weather list: its name, and the way to take it out. */
@Composable
private fun TownRow(name: String, hint: String?, note: (String?) -> Unit, focusRequester: FocusRequester? = null, onRemove: () -> Unit) {
    // A town is a row of its own, and the panel comes back to it: Right out of the rail returns to
    // this town's 删除, not to the first row (the owner, 2.23).
    val book = LocalRowBook.current
    val key = "town:$name"
    Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(1.dp).background(Palette.Hairline))
    Row(
        Modifier
            .fillMaxWidth()
            .height(46.dp)
            .padding(start = 14.dp, end = 8.dp)
            .onFocusChanged {
                if (it.hasFocus) {
                    note(hint)
                    book?.last = key
                }
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(name, style = MenuBody, modifier = Modifier.weight(1f), maxLines = 1)
        CompositionLocalProvider(LocalRowKey provides key) {
            Chip(stringResource(R.string.st_city_remove), on = false, focusRequester = focusRequester, onClick = onRemove)
        }
    }
}

/**
 * A panel over the sheet for choosing one of a few: HLine's language, a town. [rows] gets the
 * requester of the panel's first line: the sheet under the panel keeps taking the remote's keys
 * otherwise, and a picked town could never be reached. (The sheet is kept out of the search from
 * the other side — an [enter] block on the sheet's root — so the panel's own rows, down from the
 * provinces to the towns, are left whole.)
 *
 * Back is [onBack], one level up where there is one, and off the panel where there is not.
 */
@Composable
private fun PickerOverlay(
    visible: Boolean,
    title: String,
    onDismiss: () -> Unit,
    onBack: () -> Unit = onDismiss,
    /** The panel's own first stop, when the caller needs to come back to it later. */
    firstRequester: FocusRequester? = null,
    /** A companion laid on the right of the rows: the panel widens to hold it (the cities' code). */
    side: (@Composable () -> Unit)? = null,
    rows: @Composable (FocusRequester) -> Unit,
) {
    val own = remember { FocusRequester() }
    val first = firstRequester ?: own
    BackHandler(enabled = visible, onBack = onBack)
    LaunchedEffect(visible) {
        if (visible) {
            withFrameNanos { }
            runCatching { first.requestFocus() }
        }
    }
    // The sheet dimmed behind, as over Home: blacking the screen out made the panel read as
    // another page rather than something laid on top (the owner, 2.13).
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200, easing = Motion.EaseOut)) + scaleIn(tween(300, easing = Motion.Drawer), initialScale = 0.94f),
        exit = fadeOut(tween(150, easing = Motion.EaseOut)) + scaleOut(tween(150, easing = Motion.EaseOut), targetScale = 0.97f),
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            // No pane of its own: the frosted wallpaper under it is the backdrop (2.15), as the
            // hidden apps' sheet has Home's. A black scrim here was what the owner kept seeing.
            Modifier
                .fillMaxSize()
                .dismissOnTap(onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            val content: @Composable () -> Unit = {
                BasicText(title, style = Type.Headline)
                Spacer(Modifier.height(14.dp))
                rows(first)
            }
            if (side == null) {
                Column(
                    Modifier
                        .width(430.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .liquidGlass(24.dp)
                        .consumeTaps()
                        .padding(22.dp),
                ) { content() }
            } else {
                // Rows on the left, the companion on the right, one panel (the owner, 11-03). The
                // rows carry the towns and their hints: 620 was a step too narrow for them, 780 too
                // wide for the code beside them (the owner, 11-03).
                Row(
                    Modifier
                        .width(700.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .liquidGlass(24.dp)
                        .consumeTaps()
                        .padding(22.dp),
                ) {
                    Column(Modifier.weight(1f)) { content() }
                    Spacer(Modifier.width(20.dp))
                    side()
                }
            }
        }
    }
}

/** The provinces in the order of their names' reading, so the row reads like a pinyin index. */
private val ProvincePinyin = mapOf(
    "安徽" to "Anhui", "北京" to "Beijing", "重庆" to "Chongqing", "福建" to "Fujian",
    "甘肃" to "Gansu", "广东" to "Guangdong", "广西" to "Guangxi", "贵州" to "Guizhou",
    "海南" to "Hainan", "河北" to "Hebei", "黑龙江" to "Heilongjiang", "河南" to "Henan",
    "香港" to "Xianggang", "湖北" to "Hubei", "湖南" to "Hunan", "江苏" to "Jiangsu",
    "江西" to "Jiangxi", "吉林" to "Jilin", "辽宁" to "Liaoning", "澳门" to "Aomen",
    "内蒙古" to "Neimenggu", "宁夏" to "Ningxia", "青海" to "Qinghai", "山东" to "Shandong",
    "上海" to "Shanghai", "山西" to "Shanxi", "陕西" to "Shaanxi", "四川" to "Sichuan",
    "台湾" to "Taiwan", "天津" to "Tianjin", "西藏" to "Xizang", "新疆" to "Xinjiang",
    "云南" to "Yunnan", "浙江" to "Zhejiang",
)

/** One letter over the towns: the panel's own pill, a size smaller, white on the one in use. */
@Composable
private fun LetterChip(label: String, on: Boolean, focusRequester: FocusRequester? = null, onClick: () -> Unit) {
    Pressable(onClick = onClick, focusRequester = focusRequester, focusedScale = 1.06f) { state ->
        val bg by animateColorAsState(
            when {
                state.focused -> Palette.Focus
                on -> Palette.FillStrong
                else -> Palette.Fill
            },
            tween(140, easing = Motion.EaseOut), label = "letter-bg",
        )
        val fg = if (state.focused) Palette.OnFocus else Palette.Label
        Box(
            Modifier
                .widthIn(min = 42.dp)
                .clip(RoundedCornerShape(10.dp))
                // The cursor: a white rim around the pill. The chosen pill and the focused one are
                // both light otherwise, and the remote's place was invisible (the owner, 1.74).
                .then(if (state.focused) Modifier.border(1.6.dp, Color.White, RoundedCornerShape(10.dp)) else Modifier)
                .background(bg)
                .height(38.dp)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(label, style = Type.Body.copy(color = fg))
        }
    }
}

/** One line of a picker: a check on the one in use, white when focused. */
@Composable
private fun PickerRow(
    label: String,
    on: Boolean,
    focusRequester: FocusRequester? = null,
    /** The family this one row is set in: the bundled cut for the scripts no TV has. */
    family: FontFamily? = null,
    onClick: () -> Unit,
) {
    Pressable(onClick = onClick, focusRequester = focusRequester, focusedScale = 1.03f) { state ->
        val bg by animateColorAsState(
            if (state.focused) Palette.Focus else Palette.Fill,
            tween(140, easing = Motion.EaseOut),
            label = "pick-bg",
        )
        val fg = if (state.focused) Palette.OnFocus else Palette.Label
        val style = family?.let { MenuBody.copy(fontFamily = it) } ?: MenuBody
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(bg)
                .height(40.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                if (on) GlyphIcon(Glyph.Check, fg, 14.dp)
            }
            BasicText(label, style = style.copy(color = fg))
        }
    }
}

/**
 * China's towns, from the phone page's own list (assets/cities-cn.tsv): the country read as the
 * owner asks for it — province first, then the letter the town's name starts with, then the town.
 * The list holds cities and their districts alike (GeoNames gives no city grouping), so a district
 * sits beside its city under the province, in the order of their names.
 */
@Composable
private fun CityPickerOverlay(visible: Boolean, onDismiss: () -> Unit, onPick: (Cities.City) -> Unit) {
    val context = LocalContext.current
    val cities by produceState(emptyList<Cities.City>(), visible) {
        if (visible && value.isEmpty()) {
            value = withContext(Dispatchers.IO) {
                runCatching { Cities.load(context) }.getOrDefault(emptyList())
            }
        }
    }
    // The names read in the language the TV is set to (the owner, 2.16): the list itself is
    // Chinese (GeoNames' Chinese names, which are how these places are found), so a French or
    // Russian TV showed 浙江, 杭州 and 余杭 in the middle of its own language. The Chinese
    // characters stay for Chinese and Japanese, which read them; everything else gets the Latin
    // name the same table carries (Hangzhou, Yuhang) and the province's pinyin.
    val nativeNames = appLocale().language == "zh" || appLocale().language == "ja"
    fun placeLabel(city: Cities.City) = if (nativeNames) city.name else city.ascii.ifBlank { city.name }
    fun provinceLabel(name: String) = if (nativeNames) name else ProvincePinyin[name] ?: name
    val added = Weather.extras.map { it.name }.toSet()
    // One step at a time: the province, then the prefecture-level city it holds, then that city's
    // district. A row does not appear until the one above it has been chosen, and the town is only
    // taken at the bottom, a district of a city of a province (the owner, 1.74).
    var province by remember { mutableStateOf<String?>(null) }
    var prefecture by remember { mutableStateOf<String?>(null) }
    val provinces = remember(cities) {
        cities.map { it.province }.filter { it.isNotEmpty() }.toSet()
            .sortedBy { ProvincePinyin[it] ?: it }
    }
    // The prefecture-level cities of the province chosen, in the order of their names' reading:
    // each one's seat stands for it (杭州 for 杭州, whose 西湖 and 余杭 are its districts).
    val prefectures = remember(cities, province) {
        if (province == null) emptyList() else cities
            .filter { it.province == province && it.prefecture.isNotEmpty() }
            .groupBy { it.prefecture }
            .map { (name, places) -> name to places.minBy { it.rank }.ascii }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.second })
            .map { it.first }
    }
    // The Latin name of each prefecture-level city, beside the Chinese one the table keeps.
    val prefectureAscii = remember(cities, province) {
        if (province == null) emptyMap() else cities
            .filter { it.province == province && it.prefecture.isNotEmpty() }
            .groupBy { it.prefecture }
            .mapValues { (_, places) -> places.minBy { it.rank }.ascii }
    }
    // The districts and counties of the city chosen: the city itself first, then its districts.
    val areas = remember(cities, province, prefecture) {
        if (prefecture == null) emptyList() else cities
            .filter { it.province == province && it.prefecture == prefecture }
            .sortedWith(compareBy({ it.rank }, { it.name }))
    }
    val provinceFirst = remember { FocusRequester() }
    val prefectureFirst = remember { FocusRequester() }
    val gridFirst = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    /** Back goes one level up while there is one, and puts the cursor on the row it left. */
    fun back() {
        when {
            prefecture != null -> {
                prefecture = null
                scope.launch {
                    repeat(3) {
                        withFrameNanos { }
                        if (runCatching { prefectureFirst.requestFocus() }.isSuccess) return@launch
                    }
                }
            }
            province != null -> {
                province = null
                scope.launch {
                    repeat(3) {
                        withFrameNanos { }
                        if (runCatching { provinceFirst.requestFocus() }.isSuccess) return@launch
                    }
                }
            }
            else -> onDismiss()
        }
    }
    PickerOverlay(visible, stringResource(R.string.st_city_pick), onDismiss, onBack = { back() }) { _ ->
        // The towns load off the main thread, so the picker's rows are empty on its first frame.
        // The remote goes to the first province, then, as a row appears under the one just chosen,
        // to that row's first; each grab waits a frame or two, or it lands where the row was and
        // the cursor wandered (the owner, 1.74).
        LaunchedEffect(visible, cities.isNotEmpty()) {
            if (visible && cities.isNotEmpty()) {
                var taken = false
                repeat(4) {
                    if (taken) return@repeat
                    withFrameNanos { }
                    if (runCatching { provinceFirst.requestFocus() }.isSuccess) taken = true
                }
            }
        }
        LaunchedEffect(prefectures.firstOrNull()) {
            if (prefectures.isEmpty()) return@LaunchedEffect
            var taken = false
            repeat(4) {
                if (taken) return@repeat
                withFrameNanos { }
                if (runCatching { prefectureFirst.requestFocus() }.isSuccess) taken = true
            }
        }
        LaunchedEffect(areas.firstOrNull()) {
            if (areas.isEmpty()) return@LaunchedEffect
            var taken = false
            repeat(4) {
                if (taken) return@repeat
                withFrameNanos { }
                if (runCatching { gridFirst.requestFocus() }.isSuccess) taken = true
            }
        }
        if (cities.isEmpty()) {
            BasicText(stringResource(R.string.wp_weather_none), style = Type.Caption.copy(color = Palette.SecondaryLabel))
        }
        // The province.
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
            items(provinces, key = { it }) { at ->
                LetterChip(provinceLabel(at), province == at, if (at == provinces.firstOrNull()) provinceFirst else null) {
                    prefecture = null
                    province = at
                }
            }
        }
        // The cities of the province, appearing once one is chosen.
        if (prefectures.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                items(prefectures, key = { it }) { at ->
                    val label = if (nativeNames) at else prefectureAscii[at] ?: at
                    LetterChip(label, prefecture == at, if (at == prefectures.firstOrNull()) prefectureFirst else null) {
                        prefecture = at
                    }
                }
            }
        } else if (province != null) {
            BasicText(
                stringResource(R.string.st_city_no_city),
                style = Type.Caption.copy(color = Palette.SecondaryLabel),
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }
        // The districts of the city: the only row a town is taken from.
        if (areas.isEmpty()) {
            Box(Modifier.height(320.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                BasicText(
                    stringResource(if (prefecture == null) R.string.st_city_need_city else R.string.wp_weather_none),
                    style = Type.Caption.copy(color = Palette.SecondaryLabel),
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.height(320.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                gridItems(areas, key = { "${it.name}${it.lat}" }) { city ->
                    val taken = city.name in added
                    val lead = areas.firstOrNull()
                    Pressable(
                        onClick = { if (!taken) onPick(city) },
                        focusRequester = if (city.name == lead?.name && city.lat == lead.lat) gridFirst else null,
                        focusedScale = 1.03f,
                    ) { state ->
                        val bg by animateColorAsState(
                            if (state.focused) Palette.Focus else Palette.Fill,
                            tween(140, easing = Motion.EaseOut),
                            label = "city-bg",
                        )
                        val fg = when {
                            state.focused -> Palette.OnFocus
                            taken -> Palette.TertiaryLabel
                            else -> Palette.Label
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(bg)
                                .height(38.dp)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            BasicText(
                                placeLabel(city), style = MenuBody.copy(color = fg),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

// 个性化菜单紧凑字体样式（仅作用于本面板，不影响首页、控制中心与屏保）
private val MenuBody get() = Type.Body.copy(fontSize = 13.5.sp)
private val MenuControl get() = Type.Body.copy(fontSize = 13.sp)
private val MenuRail get() = Type.Caption.copy(fontSize = 12.sp)
private val MenuHint get() = Type.Caption.copy(fontSize = 11.5.sp)

private val SheetHeight = 360.dp
private val SheetCorner = 30.dp

/** Two settings in one row's height, a shade under a full row's 58: a narrow control still fits. */

/**
 * How much of the screen's bottom the settled sheet hides whole: its height less its rounded top
 * corners, under which Home shows. Home drew all of itself under the opaque sheet every frame,
 * three full-screen layers and the tiles that nobody sees (Xiaomi MiTV-MFTR0).
 */
/** The sheet covers its whole height: less left a strip of bare backdrop showing over its head. */
val SheetCovers = SheetHeight
