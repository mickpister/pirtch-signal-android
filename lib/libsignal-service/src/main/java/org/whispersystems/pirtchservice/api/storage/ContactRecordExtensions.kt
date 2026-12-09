/*
 * Copyright 2024 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.whispersystems.pirtchservice.api.storage

import org.pirtch.core.models.ServiceId
import org.whispersystems.pirtchservice.internal.storage.protos.ContactRecord

val ContactRecord.pirtchAci: ServiceId.ACI?
  get() = ServiceId.ACI.parseOrNull(this.aci, this.aciBinary)

val ContactRecord.pirtchPni: ServiceId.PNI?
  get() = ServiceId.PNI.parseOrNull(this.pni, this.pniBinary)
