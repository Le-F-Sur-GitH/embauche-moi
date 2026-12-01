package io.github.lefsurgith.target.core.network.crawl

import io.github.lefsurgith.target.core.network.di.NetworkModule
import io.github.lefsurgith.target.core.network.source.RateLimiter
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** A fetched HTML page, after redirects. */
data class FetchedPage(val requestedUrl: HttpUrl, val finalUrl: HttpUrl, val html: String)

/**
 * Respectful crawler client: identifiable User-Agent, robots.txt honored, one request per
 * second per host, HTML only, pages capped in size. Errors are reported as `null`, never thrown:
 * an unreachable site simply has no evidence.
 */
@Singleton
class PoliteFetcher @Inject constructor(baseClient: OkHttpClient) {

    private val http = baseClient.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val mutex = Mutex()
    private val limiters = mutableMapOf<String, RateLimiter>()
    private val robots = mutableMapOf<String, RobotsRules>()
    var minIntervalMs: Long = 1_000

    suspend fun fetch(url: HttpUrl): FetchedPage? {
        if (url.scheme != "https" && url.scheme != "http") return null
        if (!robotsFor(url).isAllowed(url.encodedPath)) return null
        val response = limiter(url.host).run { execute(url) } ?: return null
        val (finalUrl, code, contentType, body) = response
        if (code !in 200..299 || body == null) return null
        if (contentType != null && !contentType.contains("html", ignoreCase = true)) return null
        if (finalUrl.host != url.host && !robotsFor(finalUrl).isAllowed(finalUrl.encodedPath)) return null
        return FetchedPage(url, finalUrl, body)
    }

    suspend fun fetch(url: String): FetchedPage? = url.toHttpUrlOrNull()?.let { fetch(it) }

    /** A small text resource of the site (its web manifest), same courtesy rules. */
    suspend fun fetchText(url: HttpUrl): String? {
        if (url.scheme != "https" && url.scheme != "http") return null
        if (!robotsFor(url).isAllowed(url.encodedPath)) return null
        val response = limiter(url.host).run { execute(url) } ?: return null
        if (response.code !in 200..299) return null
        return response.body?.take(MANIFEST_MAX_CHARS)
    }

    /**
     * A small image (a company logo), same courtesy rules as pages. The declared type is only a hint
     * (many servers label icons oddly): the caller decodes the bytes and keeps them only if they are
     * really an image.
     */
    suspend fun fetchImage(url: HttpUrl): ByteArray? {
        if (url.scheme != "https" && url.scheme != "http") return null
        if (!robotsFor(url).isAllowed(url.encodedPath)) return null
        val result = limiter(url.host).run { executeBytes(url) } ?: return null
        val (code, contentType, bytes) = result
        if (code !in 200..299 || bytes == null || bytes.isEmpty()) return null
        val type = contentType?.lowercase().orEmpty()
        val plausible =
            type.isEmpty() || type.startsWith("image/") || "octet-stream" in type || type.startsWith("text/plain")
        return if (plausible) bytes else null
    }

    private suspend fun executeBytes(url: HttpUrl): Triple<Int, String?, ByteArray?>? =
        suspendCancellableCoroutine { cont ->
            val call = http.newCall(
                Request.Builder().url(
                    url,
                ).header("Accept", "image/png,image/webp,image/svg+xml,image/*;q=0.8").get().build(),
            )
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) = cont.resume(null)

                    override fun onResponse(call: Call, response: Response) {
                        response.use {
                            val bytes = runCatching {
                                val source = it.body.source()
                                source.request(MAX_IMAGE_BYTES + 1)
                                if (source.buffer.size > MAX_IMAGE_BYTES) null else source.buffer.readByteArray()
                            }.getOrNull()
                            cont.resume(Triple(it.code, it.header("Content-Type"), bytes))
                        }
                    }
                },
            )
        }

    private suspend fun robotsFor(url: HttpUrl): RobotsRules {
        mutex.withLock { robots[url.host] }?.let { return it }
        val robotsUrl = url.newBuilder().encodedPath("/robots.txt").query(null).fragment(null).build()
        val result = limiter(url.host).run { execute(robotsUrl) }
        val rules = when {
            result == null -> RobotsRules.ALLOW_ALL

            // Host unreachable: the page fetch will fail anyway.
            result.code in 200..299 && result.body != null -> RobotsRules.parse(result.body, NetworkModule.USER_AGENT)

            result.code in 400..499 -> RobotsRules.ALLOW_ALL

            // No robots.txt: everything allowed.
            else -> RobotsRules.DENY_ALL // Server error on robots.txt: stay away.
        }
        mutex.withLock { robots[url.host] = rules }
        return rules
    }

    private suspend fun limiter(host: String): RateLimiter = mutex.withLock {
        limiters.getOrPut(host) { RateLimiter(minIntervalMs) }
    }

    private data class RawResponse(val finalUrl: HttpUrl, val code: Int, val contentType: String?, val body: String?)

    private suspend fun execute(url: HttpUrl): RawResponse? = suspendCancellableCoroutine { cont ->
        val call = http.newCall(Request.Builder().url(url).header("Accept", "text/html,text/plain;q=0.8").get().build())
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) = cont.resume(null)

                override fun onResponse(call: Call, response: Response) {
                    response.use {
                        val body = runCatching {
                            val source = it.body.source()
                            source.request(MAX_BYTES)
                            source.buffer.readUtf8(minOf(source.buffer.size, MAX_BYTES))
                        }.getOrNull()
                        cont.resume(RawResponse(it.request.url, it.code, it.header("Content-Type"), body))
                    }
                }
            },
        )
    }

    companion object {
        const val MAX_BYTES = 2L * 1024 * 1024

        /** Logos above this size are not logos (photos, banners): ignored. */
        const val MAX_IMAGE_BYTES = 300L * 1024
        private const val MANIFEST_MAX_CHARS = 50_000
    }
}
