package com.fantamomo.sow.slack.methods

import com.fantamomo.sow.slack.method.*
import com.fantamomo.sow.slack.model.SlackPageInfo
import com.fantamomo.sow.slack.model.SlackSearchMatch
import com.fantamomo.sow.slack.model.TeamId
import com.fantamomo.sow.slack.model.TokenType
import com.fantamomo.sow.slack.scope.SlackScopes
import kotlinx.serialization.Serializable

object Search {

    enum class Sort(override val paramValue: String) : SlackParamValue { SCORE("score"), TIMESTAMP("timestamp") }
    enum class SortDirection(override val paramValue: String) : SlackParamValue { ASC("asc"), DESC("desc") }

    /** Person tokens only. Pages by number (`page` / `count`, at most 100 per page). */
    object Messages : PaginatedSlackMethod<Messages.Params, Messages.Response, SlackSearchMatch>(
        name = "search.messages",
        tier = SlackTier.TIER_2,
        scopes = SlackScopes.search.read or SlackScopes.search.readPublic,
        tokenTypes = TokenType.PERSON,
        params = ::Params,
        response = Response.serializer(),
        paging = SlackPaging.Numbered("messages.paging"),
    ) {
        class Params : SlackParams() {
            /** Slack's search syntax: `from:@ana in:#general after:2026-01-01 words`. */
            var query: String by required()
            /** Page size, at most 100. */
            var count: Int? by optional()
            var sort: Sort? by optional()
            var sortDir: SortDirection? by optional()
            var highlight: Boolean? by optional()
            var teamId: TeamId? by optional()

            override fun validate() {
                require(query.isNotBlank()) { "the query is empty" }
                count?.let { require(it in 1..100) { "count is 1 to 100" } }
            }
        }

        @Serializable
        class Response(val query: String? = null, val messages: Matches = Matches())

        @Serializable
        class Matches(
            val matches: List<SlackSearchMatch> = emptyList(),
            val paging: SlackPageInfo = SlackPageInfo(),
            val total: Int = 0,
        )

        override fun items(response: Response) = response.messages.matches
    }
}