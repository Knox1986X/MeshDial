package com.meshdial.app.telecom

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.telecom.TelecomManager

/**
 * Places outgoing calls through `TelecomManager.placeCall`, which routes
 * the call through MeshDial's own `InCallService` when the app holds the
 * default-dialer role.
 */
object CallLauncher {

    fun placeCall(context: Context, number: String): Result<Unit> = runCatching {
        val target = number.trim()
        require(target.isNotEmpty()) { "Empty number" }
        val uri = Uri.fromParts("tel", target, null)
        val telecomManager =
            context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager
        telecomManager.placeCall(uri, Bundle())
    }
}
