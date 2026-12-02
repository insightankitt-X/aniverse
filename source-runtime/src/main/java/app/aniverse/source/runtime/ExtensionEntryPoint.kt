package app.aniverse.source.runtime

/**
 * Entry point class names declared in an Aniyomi extension's manifest.
 *
 * Repositories built with the current extension tooling do not repeat the package the APK already
 * declares: Anikoto ships `tachiyomi.animeextension.class` as `.ExtensionGenerated`, which means
 * `eu.kanade.tachiyomi.animeextension.en.anikoto.ExtensionGenerated` - the same leading-dot
 * shorthand Android uses for `<application android:name>`. Handing the raw value to
 * `Class.forName` throws a ClassNotFoundException for every extension of such a repository, which
 * the UI can only report as "no sources".
 */
object ExtensionEntryPoint {
    /** [declared] resolved against [pkg] when it is package-relative, otherwise unchanged. */
    fun absolute(pkg: String, declared: String?): String? {
        val name = declared?.trim().orEmpty()
        if (name.isEmpty()) return null
        if (!name.startsWith(".")) return name
        val owner = pkg.trim().trimEnd('.')
        if (owner.isEmpty()) return null
        return owner + name
    }
}
