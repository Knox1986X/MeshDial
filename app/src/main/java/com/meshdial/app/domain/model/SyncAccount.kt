package com.meshdial.app.domain.model

/**
 * A mail/cloud account on the device that can own contacts, e.g.
 * `SyncAccount("user@gmail.com", "com.google")`.
 *
 * MeshDial stores contacts strictly inside one such account so the Android
 * sync adapter (Google Contacts sync, Exchange, CardDAV adapter, ...)
 * replicates them to the user's mailbox instead of keeping device-local
 * copies that would vanish on a factory reset.
 */
data class SyncAccount(
    val name: String,
    val type: String
) {
    val isGoogle: Boolean
        get() = type == TYPE_GOOGLE

    companion object {
        const val TYPE_GOOGLE = "com.google"
    }
}
