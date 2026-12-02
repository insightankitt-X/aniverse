package app.aniverse.local.data.source

import app.aniverse.local.data.db.ExtensionDao
import app.aniverse.local.data.db.ExtensionEntity
import app.aniverse.local.data.db.RepoDao
import app.aniverse.local.domain.model.SourceRef
import app.aniverse.source.api.Source
import app.aniverse.source.runtime.ExtensionLoadException
import app.aniverse.source.runtime.SourceRuntime
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The only place that turns installed extensions into usable [Source]s. Keeps a short-lived
 * descriptor cache so a screen does not pay an IPC round trip per recomposition.
 */
@Singleton
class SourceRegistry @Inject constructor(
    private val runtime: SourceRuntime,
    private val extensionDao: ExtensionDao,
    private val repoDao: RepoDao,
) {
    data class Handle(val ref: SourceRef, val source: Source)

    private data class Cached(val sources: List<Source>, val at: Long)

    private val cache = LinkedHashMap<String, Cached>()

    suspend fun enabled(): List<Handle> {
        val extensions = extensionDao.enabledInstalled()
        if (extensions.isEmpty()) return emptyList()
        val trustedRepoIds = repoDao.all().filter { it.trusted }.map { it.id }.toSet()
        return extensions.flatMap { extension ->
            val trusted = extension.repoId != null && extension.repoId in trustedRepoIds
            val sources = sourcesOf(extension.pkg)
            sources.map { source -> Handle(refOf(extension, source, trusted), source) }
        }
    }

    /**
     * The sources of a single extension, or the reason they could not be loaded. Browsing uses
     * [enabled] and stays usable when one extension is broken; the extensions screen uses this so
     * "Open" reports the real failure instead of looking like an extension without sources.
     */
    suspend fun handlesFor(pkg: String): Result<List<Handle>> {
        val extension = extensionDao.byPkg(pkg)
            ?: return Result.failure(ExtensionLoadException("This extension is no longer listed in any repository"))
        if (!extension.installed) {
            return Result.failure(ExtensionLoadException("Android does not report $pkg as installed"))
        }
        if (!extension.enabled) {
            return Result.failure(ExtensionLoadException("Sources are turned off for this extension"))
        }
        val trusted = extension.repoId?.let { id -> repoDao.byId(id)?.trusted } ?: false
        return load(pkg).map { sources ->
            sources.map { source -> Handle(refOf(extension, source, trusted), source) }
        }
    }

    suspend fun handle(pkg: String, sourceId: Long): Handle? {
        val extension = extensionDao.byPkg(pkg) ?: return null
        if (!extension.installed || !extension.enabled) return null
        val source = sourcesOf(pkg).firstOrNull { it.sourceId == sourceId } ?: return null
        val trusted = extension.repoId?.let { id -> repoDao.byId(id)?.trusted } ?: false
        return Handle(refOf(extension, source, trusted), source)
    }

    /** Drops the cached sources, e.g. after an extension is installed, updated or removed. */
    fun invalidate(pkg: String? = null) {
        if (pkg == null) cache.clear() else cache.remove(pkg)
        if (pkg != null) runtime.reset(pkg)
    }

    private fun refOf(extension: ExtensionEntity, source: Source, trusted: Boolean): SourceRef = SourceRef(
        pkg = extension.pkg,
        sourceId = source.sourceId,
        name = source.name,
        lang = source.lang,
        nsfw = extension.nsfw,
        enabled = extension.enabled,
        trusted = trusted,
    )

    private suspend fun sourcesOf(pkg: String): List<Source> = load(pkg).getOrElse { emptyList() }

    /** Failures are not cached: the user may have just re-enabled or reinstalled the extension. */
    private suspend fun load(pkg: String): Result<List<Source>> {
        val now = System.currentTimeMillis()
        cache[pkg]?.let { cached -> if (now - cached.at < CACHE_TTL_MS) return Result.success(cached.sources) }
        val result = runCatching { runtime.sources(pkg) }
        result.getOrNull()?.let { sources -> cache[pkg] = Cached(sources, now) }
        return result
    }

    private companion object {
        const val CACHE_TTL_MS = 60_000L
    }
}
