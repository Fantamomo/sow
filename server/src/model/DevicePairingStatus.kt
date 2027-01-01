package com.fantamomo.sow.server.model

enum class DevicePairingStatus {
    // created by the watch, waiting for a signed-in user to enter and confirm the code
    PENDING,
    // a signed-in user confirmed the code; connectedUser is set; waiting for the watch to poll
    APPROVED,
    // the user rejected the pairing; the watch gets an error on its next poll
    DENIED,
    // the watch received its tokens; the row is kept only until cleanup
    CONSUMED,
}