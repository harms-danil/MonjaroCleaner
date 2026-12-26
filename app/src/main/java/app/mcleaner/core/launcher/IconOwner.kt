package app.mcleaner.core.launcher

/**
 * Whose icon a cdu file is, from what the launcher's base and the PackageManager know. Pure, so the rule that
 * decides which files «Применить» removes is tested apart from Android.
 */
object IconOwner {
    enum class Kind {
        /** A launchable activity has it: by the base's component or by its label. */
        APP,

        /** The base names an installed package that has no launchable activity for it (an icon without a picture of its own). */
        PACKAGE,

        /** A file of an app that is gone: «Применить» removes it. */
        LEFTOVER,

        /** Nothing knows the title and there is no base to tell: kept as it is, never removed. */
        UNKNOWN,
    }

    /**
     * [component]: the one the base's newest row of [title] names, null when it names none. [inBase]: the base has a
     * row with this title at all. [baseRead]: the base was read and has rows of the all-apps window.
     *
     * The window adds a copy of every icon it shows to the base at each cold start, so with a base at hand a title
     * that has no row in it and no launchable app is not on screen: its app was removed after the base lost its rows
     * (seen on the car 2026-12-26: Spotify, YouTube and four more, none installed, none in the base). Without a base
     * such a title stays [Kind.UNKNOWN].
     */
    fun kind(
        component: String?,
        inBase: Boolean,
        baseRead: Boolean,
        launchable: Boolean,
        installed: (pkg: String) -> Boolean,
    ): Kind = when {
        launchable -> Kind.APP
        component != null && installed(component.substringBefore('/')) -> Kind.PACKAGE
        component != null -> Kind.LEFTOVER
        baseRead && !inBase -> Kind.LEFTOVER
        else -> Kind.UNKNOWN
    }
}
