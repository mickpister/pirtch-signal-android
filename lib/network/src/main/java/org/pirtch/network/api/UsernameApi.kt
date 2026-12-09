/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.network.api

import kotlinx.coroutines.runBlocking
import org.pirtch.core.models.ServiceId
import org.signal.libsignal.net.LookUpUsernameLinkFailure
import org.signal.libsignal.net.RequestResult
import org.signal.libsignal.net.UnauthUsernamesService
import org.signal.libsignal.usernames.Username
import org.whispersystems.pirtchservice.api.websocket.PirtchWebSocket
import java.util.UUID

/**
 * Username specific APIs related to learning service information for someone else by username.
 * For APIs to manage your own username, see [org.whispersystems.pirtchservice.api.account.AccountApi].
 */
class UsernameApi(private val unauthWebSocket: PirtchWebSocket.UnauthenticatedWebSocket) {

  /**
   * Gets the ACI for the given [username]. This is an unauthenticated request.
   *
   * A successful result with a null value means the username was not found on the server.
   * Other errors (network, decryption, etc.) are represented by the other [org.signal.libsignal.net.RequestResult] types.
   */
  fun getAciByUsername(username: Username): RequestResult<ServiceId.ACI?, Nothing> {
    return runBlocking {
      unauthWebSocket.runCatchingWithChatConnection { chatConnection ->
        UnauthUsernamesService(chatConnection).lookUpUsernameHash(username.hash)
      }.map { it?.let { ServiceId.ACI.fromLibSignal(it) } }
    }
  }

  /**
   * Gets the username for a ([serverId], [entropy]) pairing from a username link. This is an unauthenticated request.
   *
   * A successful result with a null value means no username link was found for the given server ID.
   * Other errors (network, decryption, etc.) are represented by the other [RequestResult] types.
   */
  fun getDecryptedUsernameFromLinkServerIdAndEntropy(serverId: UUID, entropy: ByteArray): RequestResult<Username?, LookUpUsernameLinkFailure> {
    return runBlocking {
      unauthWebSocket.runCatchingWithChatConnection { chatConnection ->
        UnauthUsernamesService(chatConnection).lookUpUsernameLink(serverId, entropy)
      }
    }
  }
}
