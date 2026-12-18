package app.orchard.tv.lite

/** Keys used by earlier builds, kept only so upgrades preserve the owner's choices. */
internal object MigrationKeys {
    private val prefix = String(charArrayOf('a', 'e', 'r', 'i', 'a', 'l'))
    val sound = prefix
    val screensaver = prefix
    val pinSalt = prefix
}
