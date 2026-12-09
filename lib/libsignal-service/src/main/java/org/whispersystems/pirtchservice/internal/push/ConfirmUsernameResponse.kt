package org.whispersystems.pirtchservice.internal.push

import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.databind.annotation.JsonDeserialize
import org.pirtch.network.util.JsonUtil
import java.util.UUID

/** Response body for confirming a username reservation. */
class ConfirmUsernameResponse(
  @JsonProperty
  val usernameHash: String,

  @JsonProperty
  @JsonDeserialize(using = JsonUtil.UuidDeserializer::class)
  val usernameLinkHandle: UUID
)
