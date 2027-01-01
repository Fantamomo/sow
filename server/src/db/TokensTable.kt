package com.fantamomo.sow.server.db

import org.jetbrains.exposed.v1.core.ReferenceOption
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp

/**
 * Stores access and refresh token pairs associated with users.
 *
 * Tokens follow one of two formats:
 * - `sowa-<prefix>-<access_token>` for access tokens.
 * - `sowr-<prefix>-<refresh_token>` for refresh tokens.
 *
 * The `sow` identifies this project, while the
 * trailing `a` or `r` identifies its type.
 *
 * Each token pair shares a randomly generated 16-character [prefix]
 * that serves as a public identifier for fast database lookups.
 *
 * In the future, token secrets will be hashed using a randomly
 * generated salt stored alongside the hashes in this table.
 * The prefix allows the corresponding entry and its salt to be
 * retrieved efficiently without having to hash the provided
 * secret against every stored salt.
 *
 * The prefix itself is not considered secret and must never be
 * sufficient for authentication.
 */
object TokensTable : Table("tokens") {
    val session = reference("user", SessionTable.id, onDelete = ReferenceOption.CASCADE)

    val prefix = char("prefix", 16)

    // TODO: Replace plaintext token storage with salted hashes after debugging
    val accessToken = char("access_token", 32)
    val refreshToken = char("refresh_token", 32)

    val createdAt = timestamp("created_at")
    val accessTokenExpiresAt = timestamp("access_token_expires_at")
    val refreshTokenExpiresAt = timestamp("refresh_token_expires_at")
    val accessTokenLastUsedAt = timestamp("access_token_last_used_at")
    val refreshTokenLastUsedAt = timestamp("refresh_token_last_used_at")

    init {
        uniqueIndex(prefix)
    }

    override val primaryKey = PrimaryKey(session)
}