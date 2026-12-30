package app.orchard.tv.ui.home

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.orchard.tv.BuildConfig
import app.orchard.tv.settings.HLineSettings
import app.orchard.tv.ui.theme.LocalReducedMotion
import app.orchard.tv.ui.theme.Motion
import app.orchard.tv.ui.theme.Type
import app.orchard.tv.weather.Weather
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.max

internal data class ApodEntry(
    val date: String,
    val title: String,
    val imageUrl: String,
    val explanation: String,
    val credit: String,
)

/** 解析 NASA APOD JSON 数组：过滤视频、占位图和残缺项，优先使用省流量且高画质的 url。 */
internal fun parseApodFeed(jsonText: String, maxItems: Int = 10): List<ApodEntry> {
    val arr = runCatching { JSONArray(jsonText) }.getOrNull() ?: return emptyList()
    val out = ArrayList<ApodEntry>(minOf(arr.length(), maxItems))
    for (i in arr.length() - 1 downTo 0) {
        if (out.size >= maxItems) break
        val o = arr.optJSONObject(i) ?: continue
        if (o.optString("media_type") != "image") continue
        val title = o.optString("title").trim()
        val imgUrl = o.optString("url").ifBlank { o.optString("hdurl") }.trim()
        if (title.isBlank() || imgUrl.isBlank() || title == "NASA Science" || "logo" in imgUrl) continue
        val date = o.optString("date").replace("-", "")
        if (date.length != 8) continue
        val credit = o.optString("copyright").replace('\n', ' ').trim().ifBlank { "NASA APOD" }
        val exp = o.optString("explanation").replace('\n', ' ').trim().take(240)
        out.add(ApodEntry(date = date, title = title, imageUrl = imgUrl, explanation = exp, credit = credit))
    }
    return out
}

/** 计算安全的 2 的幂下采样率，确保低配 1 GB 运存电视盒子解码后不超过 1920x1080，杜绝 OOM。 */
internal fun computeInSampleSize(rawW: Int, rawH: Int, maxW: Int = 1920, maxH: Int = 1080): Int {
    if (rawW <= 0 || rawH <= 0) return 1
    var sample = 1
    while (rawW / sample > maxW || rawH / sample > maxH) {
        sample *= 2
    }
    return max(1, sample)
}

private data class CosmosPhoto(
    val date: String,
    val title: String,
    val explanation: String,
    val credit: String,
    val file: File,
)

private object CosmosCache {
    private const val TAG = "HLineCosmos"
    private const val MAX_ITEMS = 10
    private const val REFRESH_MS = 6L * 60 * 60 * 1000

    @Volatile
    private var lastFetchMs: Long = 0L

    fun loadCached(context: Context): List<CosmosPhoto> {
        val dir = File(context.cacheDir, "cosmos")
        val idxFile = File(dir, "index.json")
        if (!idxFile.isFile) return emptyList()
        val arr = runCatching { JSONArray(idxFile.readText()) }.getOrNull() ?: return emptyList()
        val out = ArrayList<CosmosPhoto>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val date = o.optString("date")
            val f = File(dir, "$date.jpg")
            if (date.isNotBlank() && f.isFile && f.length() > 8_000) {
                out.add(
                    CosmosPhoto(
                        date = date,
                        title = o.optString("title"),
                        explanation = o.optString("explanation"),
                        credit = o.optString("credit"),
                        file = f,
                    )
                )
            }
        }
        return out
    }

    /** 拉取近期 NASA APOD 天文摄影并缓存在本地，供离线与轮播使用。 */
    fun refresh(context: Context): List<CosmosPhoto> {
        val existing = loadCached(context)
        val now = System.currentTimeMillis()
        if (existing.isNotEmpty() && now - lastFetchMs < REFRESH_MS) return existing

        val apiKey = BuildConfig.APOD_KEY.ifBlank { "DEMO_KEY" }
        val dir = File(context.cacheDir, "cosmos").apply { mkdirs() }
        val end = LocalDate.now(ZoneId.of("UTC"))
        val start = end.minusDays(18)
        val url = "https://api.nasa.gov/planetary/apod?api_key=$apiKey&start_date=$start&end_date=$end"

        val entries = runCatching { parseApodFeed(httpGet(url, 6_000, maxBytes = 2 * 1024 * 1024).decodeToString(), MAX_ITEMS) }
            .onFailure { Log.w(TAG, "APOD feed failed, trying NASA Images CDN", it) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?: runCatching { fetchNasaImagesFallback(MAX_ITEMS) }
                .onFailure { Log.w(TAG, "NASA Images fallback failed", it) }
                .getOrNull()
            ?: return existing

        val index = JSONArray()
        val keep = HashSet<String>()
        for (item in entries) {
            val file = File(dir, "${item.date}.jpg")
            if (!file.isFile || file.length() < 8_000) {
                val bytes = runCatching { httpGet(item.imageUrl, 10_000, maxBytes = 12 * 1024 * 1024) }.getOrNull() ?: continue
                if (bytes.size < 10_000) continue
                val part = File(dir, "${item.date}.jpg.part")
                runCatching {
                    part.writeBytes(bytes)
                    if (!part.renameTo(file)) {
                        part.copyTo(file, overwrite = true)
                        part.delete()
                    }
                }.onFailure { part.delete(); continue }
            }
            keep.add(file.name)
            index.put(
                JSONObject()
                    .put("date", item.date)
                    .put("title", item.title)
                    .put("explanation", item.explanation)
                    .put("credit", item.credit)
            )
            // 先落盘第一张即可秒出画面，其余继续后台补齐
            if (index.length() == 1) {
                File(dir, "index.json").writeText(index.toString())
            }
        }
        if (index.length() > 0) {
            File(dir, "index.json").writeText(index.toString())
            dir.listFiles { f -> f.extension == "jpg" && f.name !in keep }?.forEach { it.delete() }
            lastFetchMs = now
        }
        return loadCached(context)
    }

    /** api.nasa.gov 超时或限流时的备用高速源：NASA 官方 CloudFront 图库（韦伯/哈勃星云）。 */
    private fun fetchNasaImagesFallback(maxItems: Int): List<ApodEntry> {
        val url = "https://images-api.nasa.gov/search?q=james%20webb%20nebula&media_type=image&page_size=20"
        val root = JSONObject(httpGet(url, 6_000, maxBytes = 2 * 1024 * 1024).decodeToString())
        val items = root.optJSONObject("collection")?.optJSONArray("items") ?: return emptyList()
        val out = ArrayList<ApodEntry>(maxItems)
        for (i in 0 until items.length()) {
            if (out.size >= maxItems) break
            val item = items.optJSONObject(i) ?: continue
            val data = item.optJSONArray("data")?.optJSONObject(0) ?: continue
            val links = item.optJSONArray("links") ?: continue
            var href = ""
            for (j in 0 until links.length()) {
                val l = links.optJSONObject(j) ?: continue
                if (l.optString("render") == "image" && l.optString("href").endsWith(".jpg", ignoreCase = true)) {
                    href = l.optString("href")
                    break
                }
            }
            if (href.isBlank()) continue
            val title = data.optString("title").trim().ifBlank { continue }
            val date = data.optString("date_created").take(10).replace("-", "").ifBlank { "2026010$i" }
            val credit = data.optString("center").ifBlank { "NASA" }
            val desc = data.optString("description").replace('\n', ' ').trim().take(240)
            out.add(ApodEntry(date = "${date}_$i", title = title, imageUrl = href, explanation = desc, credit = credit))
        }
        return out
    }

    private fun httpGet(url: String, timeoutMs: Int, maxBytes: Int): ByteArray {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "HLineHome/${BuildConfig.VERSION_NAME}")
        }
        return try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
            conn.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > maxBytes) throw IllegalStateException("response exceeds $maxBytes bytes")
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }

    fun decode(file: File, maxW: Int = 1920, maxH: Int = 1080): ImageBitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxW, maxH)
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.path, opts)?.asImageBitmap()
        }.getOrNull()
    }
}

/**
 * NASA 每日宇宙画廊屏保（NASA APOD）：
 * 高清天文摄影 + 缓慢推镜 + 右上角极简玻璃时钟 + 左下角博物馆策展铭牌，支持遥控器左右键切图。
 */
@Composable
internal fun CosmosSaver(
    now: LocalDateTime,
    steps: SharedFlow<Int>,
    onUnavailable: () -> Unit,
) {
    val context = LocalContext.current
    val reduced = LocalReducedMotion.current
    var photos by remember { mutableStateOf<List<CosmosPhoto>>(emptyList()) }
    var index by remember { mutableIntStateOf(0) }
    var currentBitmap by remember { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(Unit) {
        val cached = withContext(Dispatchers.IO) { CosmosCache.loadCached(context) }
        if (cached.isNotEmpty()) photos = cached
        val loaded = withContext(Dispatchers.IO) { CosmosCache.refresh(context) }
        if (loaded.isEmpty()) {
            onUnavailable()
        } else {
            photos = loaded
        }
    }

    // 遥控器左右键手动切图 + 35 秒自动轮播
    LaunchedEffect(steps, photos.size) {
        if (photos.isEmpty()) return@LaunchedEffect
        launch {
            steps.collect { step ->
                if (photos.isNotEmpty()) {
                    index = (index + step + photos.size) % photos.size
                }
            }
        }
        while (photos.size > 1) {
            delay(35_000L)
            index = (index + 1) % photos.size
        }
    }

    val current = photos.getOrNull(index)
    LaunchedEffect(current?.file?.path) {
        val item = current ?: return@LaunchedEffect
        currentBitmap = withContext(Dispatchers.IO) { CosmosCache.decode(item.file) }
    }

    val push = remember { Animatable(0f) }
    LaunchedEffect(current?.date, reduced) {
        push.snapTo(0f)
        if (!reduced) drawIn(push)
    }

    val drift = saverDrift(now)
    val locale = appLocale()
    val dateWeather = remember(now.toLocalDate(), Weather.place, Weather.placeAscii, Weather.now, HLineSettings.showWeather, locale) {
        val dateStr = if (locale.language == "zh") {
            "${now.monthValue}月${now.dayOfMonth}日"
        } else {
            now.format(DateTimeFormatter.ofPattern("MMM d", locale)).uppercase(locale)
        }
        buildString {
            append(dateStr)
            if (HLineSettings.showWeather) {
                val place = if (locale.language == "zh" || locale.language == "ja") {
                    Weather.place ?: Weather.placeAscii
                } else {
                    Weather.placeAscii ?: Weather.place
                }
                if (!place.isNullOrBlank()) append("  ·  $place")
                Weather.now?.let { append(" ${it.celsius}°") }
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF040509))) {
        Crossfade(
            targetState = currentBitmap,
            animationSpec = tween(1100, easing = Motion.EaseOut),
            label = "cosmos-photo",
        ) { img ->
            if (img != null) {
                Canvas(Modifier.fillMaxSize()) {
                    drawDrawingIn(img, push.value)
                }
            }
        }

        // 影院级上下暗角，保证时钟和策展铭牌在明亮星云上同样清晰
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0x5A04060A),
                        0.38f to Color.Transparent,
                        0.72f to Color(0x7304060A),
                        1.0f to Color(0xE004060A),
                    )
                ),
        )

        // 右上角轻量时钟与日期天气
        if (HLineSettings.screensaverClock) {
            Column(
                modifier = Modifier
                    .align(if (HLineSettings.clockRight) Alignment.TopEnd else Alignment.TopStart)
                    .padding(top = 36.dp, start = 56.dp, end = 56.dp)
                    .graphicsLayer {
                        translationX = drift.x.toPx()
                        translationY = drift.y.toPx()
                    },
                horizontalAlignment = if (HLineSettings.clockRight) Alignment.End else Alignment.Start,
            ) {
                BasicText(timeText(now), style = SaverClockStyle)
                Spacer(Modifier.height(4.dp))
                BasicText(
                    dateWeather,
                    style = Type.Body.copy(
                        color = Color(0xE0CBD5E1),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.8.sp,
                    ),
                )
            }
        }

        // 左下角博物馆策展铭牌
        if (current != null) {
            AnimatedContent(
                targetState = current,
                transitionSpec = {
                    fadeIn(tween(600, delayMillis = 250, easing = Motion.EaseOut)) togetherWith
                        fadeOut(tween(350, easing = Motion.EaseOut))
                },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 56.dp, bottom = 42.dp, end = 56.dp)
                    .graphicsLayer {
                        translationX = drift.x.toPx()
                        translationY = -drift.y.toPx()
                    },
                label = "cosmos-plaque",
            ) { item ->
                Column(Modifier.widthIn(max = 720.dp)) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x24FFFFFF))
                            .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        BasicText(
                            "NASA APOD",
                            style = TextStyle(
                                color = Color(0xFFE2E8F0),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.6.sp,
                            ),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    BasicText(
                        item.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = Type.LargeTitle.copy(
                            color = Color.White,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                    if (item.explanation.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        BasicText(
                            item.explanation,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = Type.Body.copy(
                                color = Color(0xE0CBD5E1),
                                fontSize = 15.sp,
                                lineHeight = 22.sp,
                            ),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    val dateFmt = if (item.date.length == 8) {
                        "${item.date.substring(0, 4)}-${item.date.substring(4, 6)}-${item.date.substring(6, 8)}"
                    } else item.date
                    val hint = if (locale.language == "zh") "按左右键切换" else "LEFT / RIGHT TO SWITCH"
                    BasicText(
                        "CREDIT: ${item.credit.uppercase()}  ·  $dateFmt  ·  $hint",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.1.sp,
                        ),
                    )
                }
            }
        }
    }
}
