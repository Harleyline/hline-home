package app.orchard.tv.settings

/** Keys used by earlier builds, kept only so upgrades preserve the owner's choices. */
internal object MigrationKeys {
    private val prefix = String(charArrayOf('a', 'e', 'r', 'i', 'a', 'l'))
    val quality = "${prefix}_quality"
    val kind = "${prefix}_kind"
    val localePreview = "${prefix}_locale_preview"
    val screensaver = prefix
    val liveWallpaper = "$prefix:live"
    val cacheDir = "${prefix}s"
    val pinSalt = prefix
}
