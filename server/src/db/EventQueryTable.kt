package com.fantamomo.sow.server.db

import com.fantamomo.sow.server.data.SharedData
import kotlinx.serialization.json.JsonObject
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp
import org.jetbrains.exposed.v1.json.json

// events get removed from this table, when all registered devices (that are active) have read the event, or after some time
object EventQueryTable : Table("event_query") {
    val id = integer("id").autoIncrement()

    val user = reference("user", UserTable.id)

    // the index of this event, used to order events, one user cannot have two events with the same index,
    // but multiple events (of different users) can have the same user_index
    val userIndex = integer("user_index")

    val createdAt = timestamp("created_at")

    val event = json<JsonObject>("event", jsonConfig = SharedData.json)

    init {
        uniqueIndex(user, userIndex)
    }

    override val primaryKey = PrimaryKey(id)
}