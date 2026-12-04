package app.aniverse.source.runtime

/**
 * Keeps the last episode-fetch trace per series so the details screen can explain an empty list:
 * which hook answered, how many episodes each one returned, and which was skipped because the
 * extension does not implement it.
 *
 * In-memory and bounded on purpose; it is a debugging aid, never stored state.
 */
object EpisodeDiagnostics {

    private const val MAX_ENTRIES = 64

    private val entries = LinkedHashMap<String, String>()

    private fun key(sourceId: Long, remoteId: String): String = "$sourceId|$remoteId"

    fun record(sourceId: Long, remoteId: String, trace: String) {
        if (remoteId.isBlank() || trace.isBlank()) return
        synchronized(entries) {
            entries[key(sourceId, remoteId)] = trace
            while (entries.size > MAX_ENTRIES) {
                val oldest = entries.keys.firstOrNull() ?: break
                entries.remove(oldest)
            }
        }
    }

    fun last(sourceId: Long, remoteId: String): String? {
        if (remoteId.isBlank()) return null
        return synchronized(entries) { entries[key(sourceId, remoteId)] }
    }
}
