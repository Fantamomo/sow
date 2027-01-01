package com.fantamomo.sow.server.db

import com.fantamomo.sow.server.model.DevicePairingStatus
import com.fantamomo.sow.server.utils.enumerationByDynamicName
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp

// pairing is created by the watch, and one watch can only have one pairing progress at a time
// the progress is the following:
object DevicePairingTable : Table("device_pairing") {
    val device = reference("device", DeviceTable.id)

    // a random 32 char identifier, that they watch uses to pull the pairing status, created by the server
    val identifier = char("identifier", 32)

    // format XXXX-XXXX
    val userCode = char("user_code", 8)

    // hash of a secret code the watch generates, the server only knows the hash
    // after the pairing is completed, the watch will send the unhashed code to the server,
    // the server will verify that the code matches the hash and only then returns the access/refresh tokens
    val deviceCodeHash = binary("device_code_hash", 32)

    val requestIp = varchar("request_ip", 45)
    val createdAt = timestamp("created_at")
    val expiredAt = timestamp("expired_at")
    val lastPolledAt = timestamp("last_polled_at")

    val connectedUser = reference("connected_user", UserTable.id).nullable()

    val status = enumerationByDynamicName<DevicePairingStatus>("status")

    init {
        uniqueIndex(identifier)
        uniqueIndex(userCode)
    }

    override val primaryKey = PrimaryKey(device)
}