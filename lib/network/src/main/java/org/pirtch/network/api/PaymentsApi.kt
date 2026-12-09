/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.network.api

import org.pirtch.network.NetworkResult
import org.pirtch.network.websocket.WebSocketRequestMessage
import org.pirtch.network.websocket.get
import org.whispersystems.pirtchservice.api.fromWebSocketRequest
import org.whispersystems.pirtchservice.api.payments.CurrencyConversions
import org.whispersystems.pirtchservice.api.websocket.PirtchWebSocket
import org.whispersystems.pirtchservice.internal.push.AuthCredentials

/**
 * Provide payments specific network apis.
 */
class PaymentsApi(private val authWebSocket: PirtchWebSocket.AuthenticatedWebSocket) {

  /**
   * GET /v1/payments/auth
   * - 200: Success
   */
  fun getAuthorization(): NetworkResult<AuthCredentials> {
    val request = WebSocketRequestMessage.get("/v1/payments/auth")
    return NetworkResult.fromWebSocketRequest(authWebSocket, request, AuthCredentials::class)
  }

  /**
   * GET /v1/payments/conversions
   * - 200: Success
   */
  fun getCurrencyConversions(): NetworkResult<CurrencyConversions> {
    val request = WebSocketRequestMessage.get("/v1/payments/conversions")
    return NetworkResult.fromWebSocketRequest(authWebSocket, request, CurrencyConversions::class)
  }
}
