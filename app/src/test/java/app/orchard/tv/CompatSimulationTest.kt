package app.orchard.tv

import app.orchard.tv.ui.home.computeFlipTileDp
import app.orchard.tv.ui.home.computeInSampleSize
import app.orchard.tv.ui.home.parseApodFeed
import app.orchard.tv.wallpaper.ScreensaverMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 多机型 / 多分辨率 / 多 Android 版本（API 23/26/30/34）/ 弱网 / 低配电视盒子模拟兼容性测试。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [23, 26, 30, 34])
class CompatSimulationTest {

    @Test
    fun flipClockFitsAllTvResolutionsWithoutOverlap() {
        // 覆盖 720p 盒子、投影仪、标准 1080p/4K Android TV 及超宽屏
        val profiles = listOf(
            "720p TV Box" to (640f to 360f),
            "HD Projector" to (720f to 405f),
            "Standard 1080p/4K TV" to (960f to 540f),
            "Large 4K Canvas" to (1280f to 720f),
        )
        for ((name, size) in profiles) {
            val (w, h) = size
            val tile = computeFlipTileDp(w, h)
            val gap = (tile * 0.09f).coerceIn(14f, 26f)
            val totalWidth = tile * 2f + gap * 2f + 12f
            assertTrue("$name: 宽度溢出 ($totalWidth >= $w)", totalWidth <= w - 48f)
            assertTrue("$name: 高度与顶栏重叠 ($tile vs $h)", tile <= h - 120f)
            assertTrue("$name: 卡片过小 ($tile)", tile >= 148f)
        }
    }

    @Test
    fun screensaverModeHandlesNewAndUnknownKeysSafely() {
        assertEquals(ScreensaverMode.Clock, ScreensaverMode.of("flip"))
        assertEquals(ScreensaverMode.Clock, ScreensaverMode.of("clock"))
        assertEquals(ScreensaverMode.Cosmos, ScreensaverMode.of("cosmos"))
        assertEquals(ScreensaverMode.Films, ScreensaverMode.of("unknown_future_mode"))
        assertEquals(ScreensaverMode.Films, ScreensaverMode.of(null))
    }

    @Test
    fun nasaApodParserFiltersVideosPlaceholdersAndBadJson() {
        assertTrue(parseApodFeed("not-json").isEmpty())
        assertTrue(parseApodFeed("[]").isEmpty())

        val sample = """
            [
              {"date":"2026-12-28","media_type":"video","title":"YouTube Clip","url":"https://youtube.com/x"},
              {"date":"2026-12-29","media_type":"image","title":"NASA Science","url":"https://nasa.gov/logo.png"},
              {"date":"2026-12-30","media_type":"image","title":"Carina Nebula","url":"https://apod.nasa.gov/web.jpg","hdurl":"https://apod.nasa.gov/huge-15mb.png","copyright":"ESA\nWebb","explanation":"Cosmic cliffs."}
            ]
        """.trimIndent()
        val entries = parseApodFeed(sample)
        assertEquals(1, entries.size)
        val item = entries.first()
        assertEquals("20261230", item.date)
        assertEquals("Carina Nebula", item.title)
        assertEquals("https://apod.nasa.gov/web.jpg", item.imageUrl)
        assertEquals("ESA Webb", item.credit)
    }

    @Test
    fun cosmosDownsamplingProtectsLowRamTvBoxesFromOom() {
        // 6000x4000 JWST 大图必须下采样到 <= 1920x1080
        val sJwst = computeInSampleSize(6000, 4000)
        assertTrue("JWST width ${6000 / sJwst}", 6000 / sJwst <= 1920)
        assertTrue("JWST height ${4000 / sJwst}", 4000 / sJwst <= 1080)

        // 4K 大图下采样到 <= 1920x1080
        val s4k = computeInSampleSize(3840, 2160)
        assertEquals(2, s4k)

        // 1080p 原图不下采样
        assertEquals(1, computeInSampleSize(1920, 1080))
        // 异常尺寸不崩溃
        assertEquals(1, computeInSampleSize(0, -1))
    }
}
