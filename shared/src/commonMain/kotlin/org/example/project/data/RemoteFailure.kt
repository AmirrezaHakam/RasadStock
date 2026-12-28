package org.example.project.data

import io.github.jan.supabase.exceptions.HttpRequestException
import io.github.jan.supabase.exceptions.RestException
import io.github.jan.supabase.postgrest.exception.PostgrestRestException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.ResponseException
import kotlinx.serialization.SerializationException

internal enum class RemoteFailure { SCHEMA, UNAUTHORIZED, PERMISSION, TRANSPORT, RESPONSE, SERIALIZATION }

private val Throwable.httpStatus: Int?
    get() = when (this) {
        is RestException -> statusCode
        is ResponseException -> response.status.value
        else -> null
    }

internal fun Throwable.remoteFailure(): RemoteFailure? {
    if (this is SerializationException) return RemoteFailure.SERIALIZATION
    if (this is HttpRequestException || this is HttpRequestTimeoutException) return RemoteFailure.TRANSPORT
    val status = httpStatus ?: return null
    if (status == 401) return RemoteFailure.UNAUTHORIZED
    return when ((this as? PostgrestRestException)?.code) {
        "PGRST205", "PGRST204", "PGRST202", "42P01", "42703" -> RemoteFailure.SCHEMA
        "42501" -> RemoteFailure.PERMISSION
        else -> if (status == 403) RemoteFailure.PERMISSION else RemoteFailure.RESPONSE
    }
}

// SDK exception messages include request URLs, headers and sometimes row data.
internal fun Throwable.voucherDiagnostic(): String {
    val category = remoteFailure()?.name ?: "OTHER"
    val status = httpStatus ?: return category
    val code = (this as? PostgrestRestException)?.code?.takeIf {
        it.matches(Regex("PGRST[0-9]{3}|[0-9A-Z]{5}"))
    }
    return "$category HTTP=$status" + (code?.let { " code=$it" } ?: "")
}
