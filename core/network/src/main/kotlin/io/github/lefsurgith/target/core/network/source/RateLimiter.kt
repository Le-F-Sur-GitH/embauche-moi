package io.github.lefsurgith.target.core.network.source

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Spaces calls to one API so its published rate limit is never exceeded (spec 3.1, 3.4). */
class RateLimiter(private val minIntervalMs: Long, private val clock: () -> Long = System::currentTimeMillis) {
    private val mutex = Mutex()
    private var last = 0L

    suspend fun <T> run(block: suspend () -> T): T {
        mutex.withLock {
            val wait = last + minIntervalMs - clock()
            if (wait > 0) delay(wait)
            last = clock()
        }
        return block()
    }
}
