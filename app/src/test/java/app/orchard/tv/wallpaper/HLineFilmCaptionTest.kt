package app.orchard.tv.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Test

/** The place name shown as an film plays: tvOS changes it as the camera moves on. */
class HLineCaptionTest {
    // The catalogue carries a Chinese and a Latin line for every mark (HLine.captionsZh): these
    // films have the same marks in both, which is all captionAt has to choose between.
    private fun film(vararg captions: Pair<Int, String>) =
        HLineFilm("id", "Hawaii", "landscape", "url", "uhd", "dv", captions.toList(), captions.toList())

    private fun HLineFilm.captionAt(seconds: Int) = captionAt(seconds, zh = false)

    @Test fun theLabelUntilTheFirstCaption() {
        val film = film(5 to "Kauai", 40 to "Waimea Canyon")
        assertEquals("Hawaii", film.captionAt(0))
        assertEquals("Hawaii", film.captionAt(4))
    }

    @Test fun eachCaptionFromItsSecondUntilTheNext() {
        val film = film(0 to "Kauai", 40 to "Waimea Canyon", 90 to "Na Pali Coast")
        assertEquals("Kauai", film.captionAt(0))
        assertEquals("Kauai", film.captionAt(39))
        assertEquals("Waimea Canyon", film.captionAt(40))
        assertEquals("Na Pali Coast", film.captionAt(90))
        assertEquals("Na Pali Coast", film.captionAt(10_000))
    }

    @Test fun theLabelWithoutCaptions() {
        assertEquals("Hawaii", film().captionAt(30))
    }

    /** The line is picked at display time, so a language chosen after loading still reads right. */
    @Test fun theChineseLineIsTheOneAskedFor() {
        val film = HLineFilm(
            "id", "Hawaii", "landscape", "url", "uhd", "dv",
            listOf(5 to "考艾岛"), listOf(5 to "Kauai"),
        )
        assertEquals("考艾岛", film.captionAt(10, zh = true))
        assertEquals("Kauai", film.captionAt(10, zh = false))
    }
}
