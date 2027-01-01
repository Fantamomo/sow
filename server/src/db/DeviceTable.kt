package com.fantamomo.sow.server.db

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp

object DeviceTable : Table("devices") {
    val id = integer("id").autoIncrement()

    val name = varchar("name", 50)
        .nullable()

    // the Apple Push Notification device token of the watch,
    // apple does not tell us the length of this token and says the size should not be hard coded in programs
    // so we use just binary of variable length
    val apnToken = binary("apn_token")
        .nullable()

    // a token used to identify the device
    val token = char("token", 48)

    val firstSeen = timestamp("first_seen")

    init {
        uniqueIndex(token)
    }

    override val primaryKey = PrimaryKey(id)
}