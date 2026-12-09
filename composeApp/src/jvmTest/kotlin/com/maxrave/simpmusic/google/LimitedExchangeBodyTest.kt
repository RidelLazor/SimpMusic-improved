package com.maxrave.simpmusic.google

import java.nio.ByteBuffer
import java.util.concurrent.CompletionException
import java.util.concurrent.Flow
import org.junit.Assert.*
import org.junit.Test

class LimitedExchangeBodyTest {
    private class Subscription : Flow.Subscription {
        var canceled = false
        var requested = 0L
        override fun request(n: Long) { requested += n }
        override fun cancel() { canceled = true }
    }
    @Test fun acceptsAtLimitAndRequestsIncrementally() {
        val body = LimitedExchangeBody(5); val subscription = Subscription(); body.onSubscribe(subscription)
        body.onNext(mutableListOf(ByteBuffer.wrap("abc".encodeToByteArray())))
        body.onNext(mutableListOf(ByteBuffer.wrap("de".encodeToByteArray())))
        body.onComplete()
        assertEquals("abcde", body.body.toCompletableFuture().join().decodeToString())
        assertFalse(subscription.canceled); assertEquals(3, subscription.requested)
    }
    @Test fun cancelsBeforeBufferingOversizedResponse() {
        val body = LimitedExchangeBody(4); val subscription = Subscription(); body.onSubscribe(subscription)
        val buffer = ByteBuffer.wrap("12345".encodeToByteArray())
        body.onNext(mutableListOf(buffer))
        assertTrue(subscription.canceled); assertEquals(0, buffer.position())
        try { body.body.toCompletableFuture().join(); fail("oversize accepted") } catch (_: CompletionException) { }
    }
    @Test fun hidesTransportErrorDetails() {
        val body = LimitedExchangeBody(4); body.onError(IllegalStateException("private-response"))
        try { body.body.toCompletableFuture().join(); fail("failure ignored") }
        catch (e: CompletionException) { assertFalse(e.toString().contains("private-response")) }
    }
}
