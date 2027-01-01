package com.fantamomo.sow.server.db

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table

object SlackTokensTable : Table("slack_tokens") {
    val user = reference("user", UserTable.id, onDelete = ReferenceOption.CASCADE)

    val token = varchar("token", 100)
}