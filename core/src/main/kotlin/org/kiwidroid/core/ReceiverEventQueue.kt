package org.kiwidroid.core

import kotlinx.coroutines.channels.Channel

/** Bounded transport inbox. Evict only old audio, never authentication/control events. */
internal class ReceiverEventQueue<T>(private val capacity: Int, private val expendable: (T) -> Boolean) {
    init { require(capacity > 0) }
    private val queue = ArrayDeque<T>()
    val available = Channel<Unit>(Channel.CONFLATED)
    private var failure: Throwable? = null
    private var closed = false
    var droppedAudioPackets: Long = 0
        @Synchronized get
        private set

    /** False means closed or control-only overflow. Audio congestion is recoverable. */
    @Synchronized fun offer(event: T): Boolean {
        if (closed) return false
        if (queue.size == capacity) {
            val oldestAudio = queue.indexOfFirst(expendable)
            if (oldestAudio >= 0) {
                queue.removeAt(oldestAudio)
                droppedAudioPackets++
            } else if (expendable(event)) {
                droppedAudioPackets++
                return true
            } else return false
        }
        queue.addLast(event)
        available.trySend(Unit)
        return true
    }

    @Synchronized fun poll(): T? {
        if (queue.isEmpty()) {
            failure?.let { throw it }
            return null
        }
        val event = queue.removeFirst()
        if (queue.isNotEmpty() || closed) available.trySend(Unit)
        return event
    }

    @Synchronized fun close(cause: Throwable) {
        if (closed) return
        closed = true
        failure = cause
        available.trySend(Unit)
    }

    @Synchronized fun cancel() {
        closed = true
        queue.clear()
        available.cancel()
    }
}
