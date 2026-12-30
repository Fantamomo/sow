package com.fantamomo.sow.slack.scope

import com.fantamomo.sow.slack.model.TokenType
import com.fantamomo.sow.slack.model.TokenType.*

/**
 * One OAuth scope. [tokenTypes] are the tokens that can hold it (client tokens hold none, but can do
 * what the scope allows, so they are listed where a user token is). Compared by [name].
 */
class SlackScope internal constructor(val name: String, val tokenTypes: Set<TokenType>) : ScopeRequirement {
    override fun isSatisfiedBy(granted: Set<String>): Boolean = name in granted
    override val scopes: Set<SlackScope> get() = setOf(this)
    override fun equals(other: Any?): Boolean = other is SlackScope && other.name == name
    override fun hashCode(): Int = name.hashCode()
    override fun toString(): String = name
}

private val ALL = setOf(BOT, USER, CLIENT)
private val PERSON = setOf(USER, CLIENT)

private fun scope(name: String, tokenTypes: Set<TokenType> = ALL) = SlackScope(name, tokenTypes)

/** The scopes this project knows, grouped like Slack names them: `SlackScopes.channels.history`. */
@Suppress("ClassName", "SpellCheckingInspection")
object SlackScopes {

    object app_mentions {
        val read = scope("app_mentions:read", setOf(BOT))
    }

    object authorizations {
        val read = scope("authorizations:read", setOf(APP))
    }

    object channels {
        val read = scope("channels:read")
        val history = scope("channels:history")
        /** Mark public channels read, join and leave as the user. */
        val write = scope("channels:write", PERSON)
        /** Create public channels, open conversations. */
        val manage = scope("channels:manage")
    }

    object chat {
        val write = scope("chat:write")
    }

    object connections {
        /** App-level token: open Socket Mode connections. */
        val write = scope("connections:write", setOf(APP))
    }

    object dnd {
        val read = scope("dnd:read")
        val write = scope("dnd:write", PERSON)
    }

    object emoji {
        val read = scope("emoji:read")
    }

    object files {
        val read = scope("files:read")
        val write = scope("files:write")
    }

    object groups {
        val read = scope("groups:read")
        val history = scope("groups:history")
        val write = scope("groups:write")
    }

    object im {
        val read = scope("im:read")
        val history = scope("im:history")
        val write = scope("im:write")
    }

    object mpim {
        val read = scope("mpim:read")
        val history = scope("mpim:history")
        val write = scope("mpim:write")
    }

    object pins {
        val read = scope("pins:read")
        val write = scope("pins:write")
    }

    object reactions {
        val read = scope("reactions:read")
        val write = scope("reactions:write")
    }

    object search {
        /** The classic scope: search everything the user can see. */
        val read = scope("search:read", PERSON)
        val readPublic = scope("search:read.public", PERSON)
        val readPrivate = scope("search:read.private", PERSON)
        val readIm = scope("search:read.im", PERSON)
        val readMpim = scope("search:read.mpim", PERSON)
        val readFiles = scope("search:read.files", PERSON)
        val readUsers = scope("search:read.users", PERSON)
    }

    object team {
        val read = scope("team:read")
    }

    object todos {
        val read = scope("todos:read", PERSON)
        val write = scope("todos:write", PERSON)
    }

    object usergroups {
        val read = scope("usergroups:read")
        val write = scope("usergroups:write")
    }

    object users {
        val read = scope("users:read")
        val readEmail = scope("users:read.email")
        /** Set the own presence. */
        val write = scope("users:write")

        object profile {
            val read = scope("users.profile:read")
            val write = scope("users.profile:write", PERSON)
        }
    }

    /** Every scope above, as an explicit list (not filled by whichever object happened to load first). */
    val all: List<SlackScope> by lazy {
        listOf(
            app_mentions.read,
            channels.read, channels.history, channels.write, channels.manage,
            chat.write,
            connections.write,
            dnd.read, dnd.write,
            emoji.read,
            files.read, files.write,
            groups.read, groups.history, groups.write,
            im.read, im.history, im.write,
            mpim.read, mpim.history, mpim.write,
            pins.read, pins.write,
            reactions.read, reactions.write,
            search.read, search.readPublic, search.readPrivate, search.readIm, search.readMpim,
            search.readFiles, search.readUsers,
            team.read,
            todos.read, todos.write,
            usergroups.read, usergroups.write,
            users.read, users.readEmail, users.write, users.profile.read, users.profile.write,
        )
    }

    private val byName: Map<String, SlackScope> by lazy { all.associateBy { it.name } }

    /** The known scope with this name, or null. */
    fun byName(name: String): SlackScope? = byName[name]
}
