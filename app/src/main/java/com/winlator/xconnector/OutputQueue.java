package com.winlator.xconnector;

import android.os.Looper;
import android.util.Log;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * DS FOREVER #481 (1.0.33 "stopped responding", Input dispatching timed out): a touch on the game screen moved the X pointer ON THE
 * MAIN THREAD (TouchpadView -> XServer.injectPointerMoveDelta -> InputDeviceEvent.send -> XOutputStream.flush), and the socket write
 * blocked for 2.5 .. 11.5 s because the game was not reading its X connection. A write from a thread that must not block (the main
 * thread) is now COPIED into this queue and written by a background drain; every other thread writes directly as before while the
 * queue is idle, and queues behind it while it is not, so the bytes still reach the client in the order they were flushed. A flush is
 * whole messages (one XStreamLock), so a main-thread chunk dropped past [MAX_QUEUED_BYTES] (a client that has not read for minutes)
 * never splits a message. Ancillary-fd messages (ALSA, SysV shm; never the main thread) are never deferred: their fd may be closed
 * after the flush returns, so they wait for the queue to drain and go directly.
 * Not covered (unchanged): a server thread's own direct write that blocks still holds the stream lock (and any XServer lock its
 * request took), so a main-thread flush to that same client waits for it. A reply only follows that client's request, so the client
 * is reading; the report's case was an event to a client that was not.
 *
 * STALE INPUT WHILE THE CLIENT IS STALLED (GameNative PR 2331 by utkarshdalal, ported 2026-12-05): PR 2331 polls the socket before a
 * UI-thread write and drops the event while the client is not reading. The queue above already keeps the main thread from blocking,
 * so what is ported is the poll ([Sink#writable], ClientSocket.isWritable) and the drop: once the client has taken nothing for
 * [STALL_GRACE_NS] (a poll says a write would block, and no write has finished since), a main-thread / input-thread pointer motion
 * or key / button PRESS (core or XInput2) is dropped instead of queued, so a game that wakes up after tens of seconds does not
 * replay a backlog of stale moves and presses. A RELEASE is never dropped (not while stalled, not past [MAX_QUEUED_BYTES]): it is
 * queued and reaches the client in order when it reads again, so a key or button can never be left down by a drop. A press dropped
 * with its release kept is harmless (a release for a key the client saw up). Anything else (not an input event) queues as before.
 * Unlike PR 2331 the main thread never sleeps: the grace is measured, not waited, and is 500 ms rather than its 50 ms (here a
 * queued event costs only lateness, not an ANR, so a slow but reading client keeps every press).
 */
final class OutputQueue {
    interface Sink {
        void write(ByteBuffer data) throws IOException;
        void sendAncillaryMsg(ByteBuffer data, int ancillaryFd) throws IOException;
        /** PR 2331: would a write go through now without blocking (an instant poll; true when not known) */
        default boolean writable() { return true; }
    }

    /** what a flushed chunk is, for the stall's drop: anything not recognised is [OTHER] (never dropped by the stall) */
    static final int OTHER = 0, STALE_INPUT = 1, RELEASE = 2;

    /** one whole input event [data] (position .. limit, in its own byte order): a core KeyPress / ButtonPress / MotionNotify or an
     *  XInput2 (raw) press or motion = [STALE_INPUT]; a core or XInput2 key / button release = [RELEASE]; anything else [OTHER] */
    static int kindOf(ByteBuffer data) {
        int p = data.position(), n = data.remaining();
        if (n < 32) return OTHER;
        int code = data.get(p) & 0x7f;
        if (n == 32) {
            switch (code) {
                case 2: case 4: case 6: return STALE_INPUT;    // KeyPress, ButtonPress, MotionNotify
                case 3: case 5: return RELEASE;                // KeyRelease, ButtonRelease
            }
        }
        if (code == 35 && data.get(p + 1) == com.winlator.xserver.extensions.XInput2Extension.MAJOR_OPCODE) {
            long extra = data.getInt(p + 4) & 0xffffffffL;
            if (n != 32 + 4 * extra) return OTHER;             // not exactly one event
            switch (data.getShort(p + 8) & 0xffff) {
                case 2: case 4: case 6: case 13: case 15: case 17: return STALE_INPUT;  // XI press / motion, raw press / motion
                case 3: case 5: case 14: case 16: return RELEASE;                       // XI key / button release, raw release
            }
        }
        return OTHER;
    }

    /** under this: has the client stopped reading? (a full socket, and no write finished, for [STALL_GRACE_NS]) */
    private boolean stalled() {
        if (sink.writable()) { fullSinceNs = 0; return false; }
        long now = clock.getAsLong();
        if (fullSinceNs == 0) { fullSinceNs = now == 0 ? 1 : now; return false; }
        return now - fullSinceNs >= STALL_GRACE_NS;
    }

    /** under this: a write finished, so the client is reading */
    private void progressed() { fullSinceNs = 0; }

    static final int MAX_QUEUED_BYTES = 2 * 1024 * 1024;
    /** PR 2331: no write has finished and the socket stays full this long = the client has stopped reading */
    static final long STALL_GRACE_NS = 500_000_000L;
    private static final ExecutorService DRAINS = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "x-out-drain");
        t.setDaemon(true);
        return t;
    });

    private static final class Chunk {
        final ByteBuffer data;
        Chunk(ByteBuffer data) { this.data = data; }
    }

    private final Sink sink;
    private final BooleanSupplier mustNotBlock;
    private final Executor executor;
    private final int maxQueuedBytes;
    private final ArrayDeque<Chunk> queue = new ArrayDeque<>();
    private int queuedBytes;
    private boolean busy;        // a write is under way (a direct one, or the drain)
    private boolean broken;      // the drain's write failed: the client is gone
    private long dropped;
    private final LongSupplier clock;
    private long fullSinceNs;    // PR 2331: when a poll first found the socket full with no write finished since; 0 = not full
    private long droppedStale;

    OutputQueue(Sink sink) {
        this(sink, OutputQueue::onMainThread, DRAINS, MAX_QUEUED_BYTES);
    }

    OutputQueue(Sink sink, BooleanSupplier mustNotBlock, Executor executor, int maxQueuedBytes) {
        this(sink, mustNotBlock, executor, maxQueuedBytes, System::nanoTime);
    }

    OutputQueue(Sink sink, BooleanSupplier mustNotBlock, Executor executor, int maxQueuedBytes, LongSupplier clock) {
        this.sink = sink;
        this.mustNotBlock = mustNotBlock;
        this.executor = executor;
        this.maxQueuedBytes = maxQueuedBytes;
        this.clock = clock;
    }

    static boolean onMainThread() {
        // #153: the X input queue's thread neither (every touch, pad button and key is sent from it now, holding the X locks)
        if (com.winlator.xserver.XInputQueue.onInputThread()) return true;
        Looper main = Looper.getMainLooper();
        return main != null && main.isCurrentThread();
    }

    /** sends [data] (position 0 .. limit, as ClientSocket reads it); [ancillaryFd] -1 = none */
    void send(ByteBuffer data, int ancillaryFd) throws IOException {
        boolean noBlock = ancillaryFd == -1 && mustNotBlock.getAsBoolean();
        int kind = noBlock ? kindOf(data) : OTHER;
        synchronized (this) {
            if (ancillaryFd != -1) {
                while (busy) {
                    try { wait(); }
                    catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new InterruptedIOException(); }
                }
            }
            if (noBlock || busy) {
                int n = data.remaining();
                if (broken) return;
                if (kind == STALE_INPUT && stalled()) {
                    if (droppedStale++ % 1000 == 0) note("x out: the client is not reading; " + droppedStale + " stale input event(s) dropped");
                    return;
                }
                if (noBlock && kind != RELEASE && queuedBytes + n > maxQueuedBytes) {
                    if (dropped++ % 1000 == 0) note("x out: the client is not reading; " + dropped + " main-thread chunk(s) dropped");
                    return;
                }
                ByteBuffer copy = ByteBuffer.allocateDirect(n).order(data.order());
                copy.put(data).flip();
                queue.add(new Chunk(copy));
                queuedBytes += n;
                if (!busy) {
                    busy = true;
                    executor.execute(this::drain);
                }
                return;
            }
            busy = true;
        }
        try {
            if (ancillaryFd != -1) sink.sendAncillaryMsg(data, ancillaryFd);
            else sink.write(data);
        } finally {
            synchronized (this) {
                progressed();
                if (queue.isEmpty()) { busy = false; notifyAll(); }
                else executor.execute(this::drain);     // queued behind this write: the drain keeps busy
            }
        }
    }

    private void drain() {
        for (;;) {
            Chunk c;
            synchronized (this) {
                c = queue.poll();
                if (c == null) { busy = false; notifyAll(); return; }
                queuedBytes -= c.data.remaining();
            }
            try {
                sink.write(c.data);
                synchronized (this) { progressed(); }
            } catch (IOException | RuntimeException e) {
                synchronized (this) {
                    broken = true;
                    queue.clear();
                    queuedBytes = 0;
                    busy = false;
                    notifyAll();
                }
                note("x out: queued write failed: " + e);
                return;
            }
        }
    }

    synchronized int queuedBytes() { return queuedBytes; }
    synchronized long dropped() { return dropped; }
    synchronized long droppedStale() { return droppedStale; }

    private static void note(String s) {
        try { Log.w("XOutputQueue", s); } catch (Throwable ignored) { }   // JVM tests: android.util.Log is a stub
    }
}
