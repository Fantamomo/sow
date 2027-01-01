package com.fantamomo.sow.server.db

import org.jetbrains.exposed.v1.core.Table

// a user is one slack user at one team/enterprise
object UserTable : Table("users") {
    val id = integer("id")
        .autoIncrement()

    // slack team (T) or enterprise (E) id
    val teamId = varchar("team_id", 20)

    // slack user id (U or W)
    val slackUserId = varchar("slack_user_id", 20)



    override val primaryKey = PrimaryKey(id)
}