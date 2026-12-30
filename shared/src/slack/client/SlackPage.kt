package com.fantamomo.sow.slack.client

/**
 * One page: the whole [response] (body, JSON, headers), its [items], and where the next page starts.
 */
class SlackPage<R, T>(
    val response: SlackResponse<R>,
    val items: List<T>,
    /**
     * Pass to [SlackPaginator.startAt] to continue here later.
     * Null on the last page.
     */
    val nextCursor: String?,
) {
    val body: R get() = response.body
    val hasMore: Boolean get() = nextCursor != null

    override fun toString(): String = "SlackPage(items=${items.size}, hasMore=$hasMore)"
}