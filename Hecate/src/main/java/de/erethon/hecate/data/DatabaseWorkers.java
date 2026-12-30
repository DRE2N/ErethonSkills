package de.erethon.hecate.data;

import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** The threads that talk to the database. They can be asked to finish what they have before the server stops. */
class DatabaseWorkers extends ThreadPoolExecutor {

    private static final AtomicInteger THREADS = new AtomicInteger();

    private final Object idle = new Object();
    private int unfinished; // Guarded by idle

    DatabaseWorkers(int threads) {
        // The queue has no limit, so the pool never starts more than its core threads
        super(threads, threads, 60, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
                task -> new Thread(task, "Hecate database " + THREADS.incrementAndGet()));
        allowCoreThreadTimeOut(true);
    }

    @Override
    public void execute(Runnable task) {
        synchronized (idle) {
            unfinished++;
        }
        try {
            super.execute(() -> {
                try {
                    task.run();
                } finally {
                    done();
                }
            });
        } catch (RuntimeException rejected) {
            done();
            throw rejected;
        }
    }

    private void done() {
        synchronized (idle) {
            if (--unfinished == 0) idle.notifyAll();
        }
    }

    /**
     * Waits until nothing is left to do, including work that finished work asked for.
     *
     * @return how many tasks are still unfinished after that time
     */
    int awaitIdle(long timeout, TimeUnit unit) throws InterruptedException {
        long deadline = System.nanoTime() + unit.toNanos(timeout);
        synchronized (idle) {
            while (unfinished > 0) {
                long left = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
                if (left <= 0) break;
                idle.wait(left);
            }
            return unfinished;
        }
    }
}
