package com.fantamomo.sow.server.db

import org.jetbrains.exposed.v1.core.Table

object EventQueryReadMarkerTable : Table("event_query_read_marker") {
    val id = integer("id").autoIncrement()

    val session = reference("session", SessionTable.id)

    // points to the (index of the last read event) + 1, so the next event to read
    val marker = integer("marker")

    init {
        uniqueIndex(session)
    }

    override val primaryKey = PrimaryKey(EventQueryTable.id)
}