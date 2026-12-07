package com.simpmusic.media_jvm.mpv

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MpvRoomReadinessTest {
    private fun prepared(): MpvRoomReadiness = MpvRoomReadiness().apply {
        setPause(true)
        startFile()
        fileLoaded()
        setSeeking(false)
        setPausedForCache(false)
        setBufferPercent(100)
        setPositionMs(0L)
        setDurationMs(10_000L)
        setBufferedMs(2_000L)
        restart()
    }

    @Test fun nativeFileRestartPauseAndBufferAreAllRequired() {
        val r = MpvRoomReadiness()
        r.setPause(true); r.startFile(); r.fileLoaded(); r.setSeeking(false)
        r.setPausedForCache(false); r.setBufferPercent(100); r.setPositionMs(0L)
        r.setDurationMs(10_000L); r.restart()
        assertFalse("adapter ready without actual buffered data", r.isReadyAt(0L))
        r.setBufferedMs(499L); assertFalse(r.isReadyAt(0L))
        r.setBufferedMs(500L); assertTrue(r.isReadyAt(0L))
        r.setPause(false); assertFalse(r.isReadyAt(0L))
        r.setPause(true); r.setPausedForCache(true); assertFalse(r.isReadyAt(0L))
        r.setPausedForCache(null); assertFalse(r.isReadyAt(0L))
    }

    @Test fun seekWaitsForRestartActualPositionAndNewBuffer() {
        val r = prepared(); assertTrue(r.isReadyAt(0L))
        r.beginSeek(); assertFalse(r.isReadyAt(5_000L))
        r.setPositionMs(5_000L); r.setBufferedMs(2_000L)
        assertFalse("mpv has not signalled seek restart", r.isReadyAt(5_000L))
        r.restart(); r.setSeeking(true); assertFalse(r.isReadyAt(5_000L))
        r.setSeeking(false); assertTrue(r.isReadyAt(5_000L))
        assertFalse("wrong native position", r.isReadyAt(6_000L))
    }

    @Test fun fileTransitionsAndMissingPropertiesFailClosed() {
        val r = prepared(); assertTrue(r.isReadyAt(0L))
        r.startFile(); assertFalse(r.isPrepared())
        r.fileLoaded(); r.restart(); r.setSeeking(false); r.setPausedForCache(false)
        r.setPositionMs(0L); r.setBufferedMs(5_000L)
        assertFalse("new file has no cache state", r.isPrepared())
        r.setBufferPercent(100); assertTrue(r.isPrepared())
        r.setPositionMs(null); assertFalse(r.isPrepared())
        r.endFile(); r.setPositionMs(0L); assertFalse(r.isPrepared())
    }

    @Test fun shortRemainderCanBeReadyButEndOfTrackCannot() {
        val r = prepared(); r.setPositionMs(9_800L); r.setBufferedMs(200L)
        assertTrue(r.isReadyAt(9_800L))
        r.setPositionMs(10_000L); assertFalse(r.isPrepared())
    }
}
