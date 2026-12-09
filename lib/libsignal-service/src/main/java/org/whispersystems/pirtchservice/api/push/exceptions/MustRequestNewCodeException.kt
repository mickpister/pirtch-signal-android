package org.whispersystems.pirtchservice.api.push.exceptions

import org.pirtch.network.exceptions.NonSuccessfulResponseCodeException

class MustRequestNewCodeException : NonSuccessfulResponseCodeException(409)
