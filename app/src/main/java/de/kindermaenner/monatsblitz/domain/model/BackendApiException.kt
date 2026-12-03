package de.kindermaenner.monatsblitz.domain.model

/**
 * Domain exception representing a failed HTTP / backend API call with an already-extracted
 * human-readable error message from the server response.
 */
class BackendApiException(
    val httpCode: Int?,
    override val message: String,
    cause: Throwable? = null
) : Exception(message, cause)
