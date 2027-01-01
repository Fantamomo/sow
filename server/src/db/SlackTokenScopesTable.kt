package com.fantamomo.sow.server.db

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table

object SlackTokenScopesTable : Table("slack_token_scopes") {
    val user = reference("user", SlackTokensTable.user, onDelete = ReferenceOption.CASCADE)

    // the longest scope name has 34 chars, so 40
    val name = varchar("name", 40)
}