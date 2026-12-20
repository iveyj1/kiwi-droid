package org.kiwidroid.core

import java.io.IOException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.*

class ReceiverEventQueueTest {
    private data class Packet(val id: Int, val audio: Boolean = true)
    @Test fun `congestion discards oldest audio without losing or reordering controls`() {
        val queue = ReceiverEventQueue<Packet>(4) { it.audio }
        assertTrue(queue.offer(Packet(0, false)))
        assertTrue(queue.offer(Packet(1)))
        assertTrue(queue.offer(Packet(2, false)))
        assertTrue(queue.offer(Packet(3)))
        assertTrue(queue.offer(Packet(4)))
        assertTrue(queue.offer(Packet(5, false)))
        assertEquals(listOf(0, 2, 4, 5), List(4) { queue.poll()!!.id })
        assertEquals(2L, queue.droppedAudioPackets)
        assertNull(queue.poll())
    }
    @Test fun `full control queue drops new audio but never silently discards another control`() {
        val queue = ReceiverEventQueue<Packet>(2) { it.audio }
        queue.offer(Packet(0, false)); queue.offer(Packet(1, false))
        assertTrue(queue.offer(Packet(2)))
        assertFalse(queue.offer(Packet(3, false)))
        assertEquals(listOf(0, 1), List(2) { queue.poll()!!.id })
        assertEquals(1L, queue.droppedAudioPackets)
    }
    @Test fun `large audio burst stays bounded keeps newest packets and continues afterward`() {
        val queue = ReceiverEventQueue<Packet>(64) { it.audio }
        repeat(10000) { assertTrue(queue.offer(Packet(it))) }
        assertEquals(9936L, queue.droppedAudioPackets)
        assertEquals((9936..9999).toList(), List(64) { queue.poll()!!.id })
        assertNull(queue.poll())
        assertTrue(queue.offer(Packet(10000)))
        assertEquals(10000, queue.poll()!!.id)
    }
    @Test fun `conflated notifications drain every packet and then propagate original failure`() = runBlocking {
        val queue = ReceiverEventQueue<Packet>(3) { it.audio }
        repeat(3) { queue.offer(Packet(it)) }
        val failure = IOException("Disconnected")
        queue.close(failure)
        queue.close(IOException("Later failure"))
        assertFalse(queue.offer(Packet(4)))
        withTimeout(1000) {
            repeat(3) { queue.available.receive(); assertEquals(it, queue.poll()!!.id) }
            queue.available.receive()
            assertSame(failure, assertFailsWith<IOException> { queue.poll() })
        }
        queue.cancel()
    }
    @Test fun `cancellation clears backlog and refuses late callbacks`() {
        val queue = ReceiverEventQueue<Packet>(2) { it.audio }
        queue.offer(Packet(1)); queue.cancel()
        assertNull(queue.poll())
        assertFalse(queue.offer(Packet(2)))
        assertTrue(queue.available.tryReceive().isClosed)
    }
}
