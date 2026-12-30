package de.erethon.hecate.data;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * Runs asynchronous work one after another for each key, in the order it was asked for.
 * Different keys don't wait for each other.
 */
class SerialWork<K> {

    private final Map<K, CompletableFuture<?>> last = new HashMap<>();

    /** Starts the work as soon as everything before it is done, even if that failed. */
    <T> CompletableFuture<T> run(K key, Supplier<CompletableFuture<T>> work) {
        CompletableFuture<T> next;
        synchronized (last) {
            CompletableFuture<?> previous = last.getOrDefault(key, CompletableFuture.completedFuture(null));
            next = after(previous, work);
            last.put(key, next);
        }
        next.whenComplete((ignored, error) -> {
            synchronized (last) {
                last.remove(key, next);
            }
        });
        return next;
    }

    /** Starts the work as soon as the other is done, even if that failed. */
    static <T> CompletableFuture<T> after(CompletableFuture<?> previous, Supplier<CompletableFuture<T>> work) {
        return previous.handle((ignored, error) -> null).thenCompose(ignored -> work.get());
    }
}
