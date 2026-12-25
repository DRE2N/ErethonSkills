package de.erethon.hecate.data;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SerialWorkTest {

    private final SerialWork<String> work = new SerialWork<>();
    private final List<String> started = new ArrayList<>();

    @Test
    void workOnTheSameKeyWaitsForTheWorkBeforeIt() {
        CompletableFuture<Void> first = new CompletableFuture<>();
        start("bank", "first", first);
        start("bank", "second", new CompletableFuture<>());
        start("other", "elsewhere", new CompletableFuture<>());
        assertEquals(List.of("first", "elsewhere"), started);

        first.complete(null);
        assertEquals(List.of("first", "elsewhere", "second"), started);
    }

    @Test
    void failedWorkDoesNotBlockTheNext() {
        CompletableFuture<Void> first = new CompletableFuture<>();
        CompletableFuture<Void> failed = start("bank", "first", first);
        CompletableFuture<Void> second = start("bank", "second", CompletableFuture.completedFuture(null));
        CompletableFuture<Void> pending = work.pending();
        assertFalse(pending.isDone());

        first.completeExceptionally(new IllegalStateException());
        assertTrue(failed.isCompletedExceptionally());
        assertTrue(second.isDone() && !second.isCompletedExceptionally());
        assertTrue(pending.isDone() && !pending.isCompletedExceptionally());
    }

    private CompletableFuture<Void> start(String key, String name, CompletableFuture<Void> result) {
        return work.run(key, () -> {
            started.add(name);
            return result;
        });
    }
}
