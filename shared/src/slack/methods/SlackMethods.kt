package com.fantamomo.sow.slack.methods

import com.fantamomo.sow.slack.method.SlackMethod
import com.fantamomo.sow.slack.scope.SlackScope
import com.fantamomo.sow.slack.scope.scopesToRequest

/**
 * Every defined method. Use it as an allowlist (only these may be called through something that
 * forwards calls) or to compute the scopes an app needs.
 */
object SlackMethods {
    val all: List<SlackMethod<*, *>> by lazy {
        listOf(
            Auth.Test,
            Apps.ConnectionsOpen, Apps.EventAuthorizationsList,
            Users.Info, Users.List, Users.GetPresence, Users.ProfileGet,
            Conversations.List, Conversations.Info, Conversations.History, Conversations.Replies,
            Conversations.Members, Conversations.Mark, Conversations.Open,
            Chat.PostMessage, Chat.Update, Chat.Delete, Chat.GetPermalink,
            Reactions.Add, Reactions.Remove, Reactions.Get, Reactions.List,
            Search.Messages,
            Emoji.List,
            Dnd.Info,
            Files.Info,
            Pins.List,
            Team.Info,
            UserGroups.List,
        )
    }

    private val byName: Map<String, SlackMethod<*, *>> by lazy { all.associateBy { it.name } }

    /** The defined method with this name, or null. */
    fun byName(name: String): SlackMethod<*, *>? = byName[name]

    /** The scopes to request so that every one of [methods] works. */
    fun scopesFor(methods: Iterable<SlackMethod<*, *>>): Set<SlackScope> = scopesToRequest(methods.map { it.scopes })
}
