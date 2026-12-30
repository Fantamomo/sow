package com.fantamomo.sow.slack.client

import com.fantamomo.sow.slack.method.PaginatedSlackMethod
import com.fantamomo.sow.slack.method.SlackParams
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList

/**
 * Pages through a [PaginatedSlackMethod]. The builder block runs again for every page, so each page
 * sends the same parameters plus its cursor. Choose how much to load:
 *
 * - [first] / [page]: one call. Use it when the client pages itself (keep [SlackPage.nextCursor]).
 * - [pages]: a flow of pages, each loaded when collected.
 * - [items]: a flow of single items across pages.
 * - [all]: everything up to a limit in one list.
 *
 * Every page counts against the rate limit and is cached by itself (the cursor is part of the key).
 */
@ConsistentCopyVisibility
data class SlackPaginator<P : SlackParams, R, T> internal constructor(
    private val client: SlackClient,
    val method: PaginatedSlackMethod<P, R, T>,
    private val block: P.() -> Unit,
    private val start: String? = null,
    private val maxPages: Int? = null,
    private val maxItems: Int? = null,
) {
    // Every setter returns a new paginator

    /**
     * A paginator that starts at this cursor (a [SlackPage.nextCursor] from earlier) instead of the first page.
     */
    fun startAt(cursor: String?): SlackPaginator<P, R, T> =
        copy(start = cursor)

    /**
     * A paginator whose [pages], [items] and [all] stop after this many pages.
     */
    fun maxPages(max: Int?): SlackPaginator<P, R, T> {
        require(max == null || max > 0) { "maxPages must be greater than 0" }
        return copy(maxPages = max)
    }

    /**
     * A paginator whose [pages], [items] and [all] stop once this many items were loaded.
     */
    fun maxItems(max: Int?): SlackPaginator<P, R, T> {
        require(max == null || max > 0) { "maxItems must be greater than 0" }
        return copy(maxItems = max)
    }

    /**
     * Loads the page at [cursor] (by default the one set with [startAt]).
     */
    suspend fun page(cursor: String? = start): SlackPage<R, T> {
        val params = method.newParams().apply(block)
        val paging = if (cursor != null) mapOf(method.paging.param to cursor) else emptyMap()
        val response = client.execute(method, params, paging)
        val items = if (response.ok) method.items(response.body) else emptyList()
        return SlackPage(response, items, if (response.ok) method.paging.next(response.json) else null)
    }

    /**
     * The first page's whole answer.
     */
    suspend fun first(): SlackResponse<R> = page().response

    /**
     * Pages one after another until the last one, [maxPages] or [maxItems].
     */
    fun pages(): Flow<SlackPage<R, T>> = pages(maxPages, maxItems)

    /**
     * Single items across pages, at most [maxItems].
     */
    fun items(): Flow<T> = items(maxPages, maxItems)

    /**
     * Everything up to [maxItems] / [maxPages]. Without either, the whole list.
     */
    suspend fun all(maxItems: Int? = this.maxItems, maxPages: Int? = this.maxPages): List<T> {
        require(maxItems == null || maxItems > 0) { "maxItems must be greater than 0" }
        require(maxPages == null || maxPages > 0) { "maxPages must be greater than 0" }
        return items(maxPages, maxItems).toList()
    }

    private fun pages(maxPages: Int?, maxItems: Int?): Flow<SlackPage<R, T>> = flow {
        var cursor = start
        var pages = 0
        var items = 0
        val seen = HashSet<String>()
        while (true) {
            val page = page(cursor)
            emit(page)
            pages++
            items += page.items.size
            val next = page.nextCursor ?: break
            if (!seen.add(next)) break // Slack repeated a cursor: stop instead of looping forever
            if (maxPages != null && pages >= maxPages) break
            if (maxItems != null && items >= maxItems) break
            cursor = next
        }
    }

    private fun items(maxPages: Int?, maxItems: Int?): Flow<T> = flow {
        val max = maxItems ?: Int.MAX_VALUE
        var count = 0
        pages(maxPages, maxItems).collect { page ->
            for (item in page.items) {
                if (count >= max) return@collect
                emit(item)
                count++
            }
        }
    }
}
