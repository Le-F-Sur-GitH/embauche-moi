package io.github.lefsurgith.target.core.ai.provider

import io.github.lefsurgith.target.core.ai.LlmError
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

internal val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

internal fun JsonObject.toRequestBody(): RequestBody = toString().toRequestBody(JSON_MEDIA_TYPE)

internal data class HttpReply(val code: Int, val body: String, val retryAfter: String?)

/** Executes [request] asynchronously; the call is cancelled with the coroutine. */
internal suspend fun okhttp3.OkHttpClient.await(request: Request): HttpReply = suspendCancellableCoroutine { cont ->
    val call = newCall(request)
    cont.invokeOnCancellation { call.cancel() }
    call.enqueue(
        object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    cont.resume(HttpReply(it.code, it.body.string(), it.header("Retry-After")))
                }
            }
        },
    )
}

/** Maps an HTTP failure to a provider-neutral error. */
internal fun httpError(reply: HttpReply, json: Json): LlmError = when {
    isBillingProblem(reply.code, errorMessage(reply.body, json)) -> LlmError.QuotaExhausted
    else -> statusError(reply, json)
}

/**
 * "You exceeded your current quota, please check your plan and billing details", "billing not
 * enabled", "insufficient credit": a 429 or 403 about money, not about speed.
 */
internal fun isBillingProblem(code: Int, message: String?): Boolean {
    if (code != 429 && code != 403 && code != 402) return false
    if (code == 402) return true
    val m = message?.lowercase() ?: return false
    return BILLING_WORDS.any { it in m }
}

private val BILLING_WORDS = listOf(
    "billing",
    "quota",
    "credit",
    "insufficient",
    "exceeded your current",
    "payment",
    "prepay",
    "balance",
)

private fun statusError(reply: HttpReply, json: Json): LlmError = when (reply.code) {
    401, 403 -> LlmError.Unauthorized
    429 -> LlmError.RateLimited(reply.retryAfter?.toDoubleOrNull()?.let { (it * 1000).toLong() })
    408, 409, in 500..599 -> LlmError.ServerError(reply.code)
    else -> LlmError.InvalidRequest(reply.code, errorMessage(reply.body, json))
}

private fun errorMessage(body: String, json: Json): String? = runCatching {
    val error = json.parseToJsonElement(body).jsonObject["error"]
    when (error) {
        is JsonObject -> error["message"]?.jsonPrimitive?.contentOrNull
        else -> error?.jsonPrimitive?.contentOrNull
    }
}.getOrNull()?.take(300)
