package org.whispersystems.pirtchservice.api.push.exceptions

import org.pirtch.network.exceptions.NonSuccessfulResponseCodeException

class HttpConflictException : NonSuccessfulResponseCodeException(409)
