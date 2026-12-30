package de.erethon.hecate.data;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseWorkersTest {

    private final DatabaseWorkers workers = new DatabaseWorkers(4);

    @AfterEach
    void stop() {
        workers.shutdownNow();
    }

    @Test
    void waitsForWritesThatOtherWritesAskFor() throws InterruptedException {
        AtomicInteger written = new AtomicInteger();
        CompletableFuture<Void> chain = CompletableFuture.completedFuture(null);
        for (int i = 0; i < 50; i++) {
            chain = chain.thenCompose(ignored -> CompletableFuture.runAsync(written::incrementAndGet, workers));
        }
        assertEquals(0, workers.awaitIdle(10, TimeUnit.SECONDS));
        assertEquals(50, written.get());
    }

    @Test
    void usesAllThreads() throws InterruptedException {
        CountDownLatch together = new CountDownLatch(4);
        for (int i = 0; i < 4; i++) {
            workers.execute(() -> {
                together.countDown();
                try {
                    together.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
        assertTrue(together.await(10, TimeUnit.SECONDS));
    }

    @Test
    void givesUpAfterTheTimeAndCountsWhatIsLeft() throws InterruptedException {
        CountDownLatch stuck = new CountDownLatch(1);
        workers.execute(() -> {
            try {
                stuck.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        assertEquals(1, workers.awaitIdle(20, TimeUnit.MILLISECONDS));
        stuck.countDown();
        assertEquals(0, workers.awaitIdle(10, TimeUnit.SECONDS));
    }

    @Test
    void forgetsFailedAndRejectedTasks() throws InterruptedException {
        CompletableFuture.runAsync(() -> { throw new IllegalStateException(); }, workers);
        assertEquals(0, workers.awaitIdle(10, TimeUnit.SECONDS));
        workers.shutdown();
        assertThrows(RejectedExecutionException.class, () -> workers.execute(() -> { }));
        assertEquals(0, workers.awaitIdle(10, TimeUnit.SECONDS));
    }
}
