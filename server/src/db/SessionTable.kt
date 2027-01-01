package com.fantamomo.sow.server.db

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp

object SessionTable : Table("session") {
    val id = integer("id").autoIncrement()

    val user = reference("user", UserTable.id, onDelete = ReferenceOption.CASCADE)
    val device = reference("device", DeviceTable.id, onDelete = ReferenceOption.CASCADE)

    val createdAt = timestamp("created_at")
    val lastUsedAt = timestamp("last_used_at")

    init {
        uniqueIndex(user, device)
    }

    override val primaryKey = PrimaryKey(id)
}