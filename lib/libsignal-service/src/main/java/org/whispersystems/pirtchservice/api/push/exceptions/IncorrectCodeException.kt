package org.whispersystems.pirtchservice.api.push.exceptions

import org.pirtch.network.exceptions.NonSuccessfulResponseCodeException

class IncorrectCodeException : NonSuccessfulResponseCodeException(403)
