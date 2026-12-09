/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.whispersystems.pirtchservice.api.groupsv2

import org.pirtch.network.NetworkResult
import org.pirtch.network.websocket.WebSocketRequestMessage
import org.pirtch.network.websocket.get
import org.whispersystems.pirtchservice.api.fromWebSocketRequest
import org.whispersystems.pirtchservice.api.websocket.PirtchWebSocket
import java.io.IOException
import kotlin.time.Duration.Companion.days

/**
 * Allow [GroupsV2Api] to have a partial kotlin conversion by putting more kotlin friendly calls here.
 */
object GroupsV2ApiHelper {
  /**
   * Provides 7 days of credentials, which you should cache.
   *
   * GET /v1/certificate/auth/group?redemptionStartSeconds=[todaySeconds]&redemptionEndSeconds=`todaySecondsPlus7DaysOfSeconds`&v101=true
   * - 200: Success
   */
  @JvmStatic
  @Throws(IOException::class)
  fun getCredentials(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket, todaySeconds: Long): CredentialResponse {
    val todayPlus7 = todaySeconds + 7.days.inWholeSeconds
    val request = WebSocketRequestMessage.get("/v1/certificate/auth/group?redemptionStartSeconds=$todaySeconds&redemptionEndSeconds=$todayPlus7&v101=true")
    return NetworkResult.fromWebSocketRequest(authWebSocket, request, CredentialResponse::class).successOrThrow()
  }
}
