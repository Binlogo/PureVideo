package dev.njzy.purevideo.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async

/** A card, hero and tint sampler may all be waiting for the same bitmap. */
internal class SharedArtLoads<T>(private val scope: CoroutineScope) {
    private class Load<T>(val result: Deferred<T>, var readers: Int = 0)

    private val pending = mutableMapOf<String, Load<T>>()

    suspend fun await(key: String, decode: suspend () -> T): T {
        val load = synchronized(pending) {
            pending.getOrPut(key) {
                Load(scope.async(start = CoroutineStart.LAZY) { decode() })
            }.also { it.readers++ }
        }
        try {
            return load.result.await()
        } finally {
            val last = synchronized(pending) {
                if (--load.readers == 0) pending.remove(key) else null
            }
            last?.result?.cancel()
        }
    }
}
