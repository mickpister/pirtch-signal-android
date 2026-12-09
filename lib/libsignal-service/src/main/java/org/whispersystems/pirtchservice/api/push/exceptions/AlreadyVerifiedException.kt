package org.whispersystems.pirtchservice.api.push.exceptions

import org.pirtch.network.exceptions.NonSuccessfulResponseCodeException

class AlreadyVerifiedException : NonSuccessfulResponseCodeException(409)
