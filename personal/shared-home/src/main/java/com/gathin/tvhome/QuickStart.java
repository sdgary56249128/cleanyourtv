package com.gathin.tvhome;

import android.os.Process;
import android.os.SystemClock;

/**
 * Keeps one core busy for the length of a movement. Between two keys these TVs drop to an eighth of their speed and
 * need several frames to come back, which is when frames were late; Android gives an app no other way to ask.
 */
final class QuickStart {
    /** As long as the longest movement a key starts. */
    private static final int LASTS_MS = 450;
    private static final Object LOCK = new Object();
    private static volatile long until;
    private static Thread worker;

    private QuickStart() {}

    static void go() {
        synchronized (LOCK) {
            until = SystemClock.uptimeMillis() + LASTS_MS;
            if (worker == null) {
                worker = new Thread(QuickStart::run, "quick-start");
                worker.setDaemon(true);
                worker.start();
            } else LOCK.notifyAll();
        }
    }

    private static void run() {
        // Below everything that draws: it only takes a core nobody wants.
        Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT + Process.THREAD_PRIORITY_LESS_FAVORABLE);
        while (true) {
            long spin = 0;
            while (SystemClock.uptimeMillis() < until) for (int i = 0; i < 2000; i++) spin += i;
            synchronized (LOCK) {
                try { while (SystemClock.uptimeMillis() >= until) LOCK.wait(); }
                catch (InterruptedException stop) { return; }
            }
            if (spin == 42) until = 0;   // keeps the loop from being optimised away
        }
    }
}
