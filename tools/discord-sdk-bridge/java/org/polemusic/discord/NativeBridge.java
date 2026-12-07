package org.polemusic.discord;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

/** Experimental SDK bridge. Not connected to the production app. */
public final class NativeBridge implements AutoCloseable {
    static { System.loadLibrary("pole_discord_bridge"); }
    private volatile Thread sdkThread;
    private final ScheduledExecutorService thread = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "pole-discord-sdk");
        t.setDaemon(true);
        sdkThread = t;
        return t;
    });
    private final AtomicBoolean closed = new AtomicBoolean();
    // Created, accessed and destroyed only by the SDK thread.
    private long handle;

    public NativeBridge(long applicationId) throws Exception {
        if (applicationId <= 0) throw new IllegalArgumentException("Application ID must be positive");
        try {
            handle = thread.submit(() -> nativeCreate(applicationId)).get();
            if (handle == 0) throw new IllegalStateException("Discord SDK initialization failed");
            thread.scheduleWithFixedDelay(() -> nativePoll(handle), 0, 50, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            thread.shutdownNow();
            throw e;
        }
    }
    private <T> CompletableFuture<T> onSdk(Function<Long, T> action) {
        CompletableFuture<T> result = new CompletableFuture<>();
        if (closed.get()) {
            result.completeExceptionally(new IllegalStateException("Bridge is closed"));
            return result;
        }
        try {
            thread.execute(() -> {
                if (closed.get()) { result.completeExceptionally(new IllegalStateException("Bridge is closed")); return; }
                try { result.complete(action.apply(handle)); }
                catch (Throwable e) { result.completeExceptionally(e); }
            });
        } catch (java.util.concurrent.RejectedExecutionException e) {
            result.completeExceptionally(e);
        }
        return result;
    }
    public CompletableFuture<Boolean> login() { return onSdk(h -> nativeLogin(h)); }
    public CompletableFuture<Integer> state() { return onSdk(h -> nativeState(h)); }
    public CompletableFuture<Integer> presenceState() { return onSdk(h -> nativePresenceState(h)); }
    public CompletableFuture<Void> setSharing(boolean enabled) { return onSdk(h -> { nativeSetSharing(h, enabled); return null; }); }
    public CompletableFuture<Void> clear() { return onSdk(h -> { nativeClear(h); return null; }); }
    /** Start and end are Unix epoch milliseconds; pass zero for no timestamps. */
    public CompletableFuture<Boolean> update(String title, String artist, long start, long end) {
        if (title == null || artist == null || start < 0 || end < 0) {
            CompletableFuture<Boolean> error = new CompletableFuture<>();
            error.completeExceptionally(new IllegalArgumentException("Invalid song or timestamps"));
            return error;
        }
        byte[] titleUtf8 = title.getBytes(StandardCharsets.UTF_8);
        byte[] artistUtf8 = artist.getBytes(StandardCharsets.UTF_8);
        return onSdk(h -> nativeUpdate(h, titleUtf8, artistUtf8, start, end));
    }
    public CompletableFuture<Void> logout() { return onSdk(h -> { nativeLogout(h); return null; }); }
    @Override public void close() throws Exception {
        // Future continuations may execute on this same thread; blocking there deadlocks the SDK.
        if (Thread.currentThread() == sdkThread) throw new IllegalStateException("Close from another thread");
        if (!closed.compareAndSet(false, true)) return;
        try { thread.submit(() -> { nativeDestroy(handle); handle = 0; }).get(); }
        finally { thread.shutdownNow(); }
    }
    private static native long nativeCreate(long id);
    private static native void nativePoll(long handle);
    private static native boolean nativeLogin(long handle);
    private static native int nativeState(long handle);
    private static native int nativePresenceState(long handle);
    private static native void nativeSetSharing(long handle, boolean enabled);
    private static native void nativeClear(long handle);
    private static native boolean nativeUpdate(long handle, byte[] title, byte[] artist, long start, long end);
    private static native void nativeLogout(long handle);
    private static native void nativeDestroy(long handle);
}
