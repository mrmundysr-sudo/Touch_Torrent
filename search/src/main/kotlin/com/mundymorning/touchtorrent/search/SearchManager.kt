package com.mundymorning.touchtorrent.search

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs a query against the enabled providers in parallel; one failing provider never hides the others.
 * [builtIns] ship with the app; the user's own sources are added on top by [providers].
 */
class SearchManager(val builtIns: List<SearchProvider>) {
    fun providers(sources: List<UserSource>): List<SearchProvider> = ProviderRegistry.all(builtIns, sources)

    suspend fun search(
        query: String,
        category: Category,
        providers: List<SearchProvider>,
        enabledIds: Set<String>,
    ): SearchOutcome = coroutineScope {
        val active = providers.filter { it.id in enabledIds }
        val runs = active.map { p ->
            async(Dispatchers.IO) {
                try {
                    val r = withTimeoutOrNull(PROVIDER_TIMEOUT_MS) { p.search(query, category) }
                    if (r == null) Triple(p.name, emptyList<Torrent>(), "timed out after ${PROVIDER_TIMEOUT_MS / 1000} s")
                    else Triple(p.name, r, null as String?)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Triple(p.name, emptyList<Torrent>(), (e.message ?: e.javaClass.simpleName).take(200))
                }
            }
        }
        val done = runs.awaitAll()
        SearchOutcome(
            results = done.flatMap { it.second }.distinctBy { it.id },
            errors = done.mapNotNull { d -> d.third?.let { d.first to it } }.toMap(),
            searched = active.map { it.name },
        )
    }

    private companion object {
        const val PROVIDER_TIMEOUT_MS = 25_000L
    }
}
