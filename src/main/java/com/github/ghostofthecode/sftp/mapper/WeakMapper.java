package com.github.ghostofthecode.sftp.mapper;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import lombok.SneakyThrows;

public class WeakMapper<T> {
    final ReferenceQueue<T> freedItems = new ReferenceQueue<>();
    final Map<WeakWrapper<T>, WeakReference<T>> realToWrapper = new ConcurrentHashMap<>();

    public void startCleanupTask() {
        record CleanupTask<T>(
            WeakReference<WeakMapper<T>> weakMapperRef,
            ReferenceQueue<T> freedItems,
            Map<WeakWrapper<T>, WeakReference<T>> realToWrapper
        ) implements Runnable {
            @Override @SneakyThrows
            public void run() {
                try {
                    while (true) {
                        var toRemove = freedItems.remove(Duration.ofMinutes(5).toMillis());
                        if (weakMapperRef.refersTo(null)) {
                            break;
                        }
                        if (toRemove != null) {
                            realToWrapper.remove(toRemove);
                        }
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }

        Thread.ofVirtual().start(
            new CleanupTask<>(
                new WeakReference<>(this),
                freedItems,
                realToWrapper
            )
        );
    }

    public T putIfAbsent(T key, Supplier<T> source) {
        Object[] ret = new Object[1];

        realToWrapper.compute(
            new WeakWrapper<>(key, freedItems),
            (k, v) -> 
                v == null || (ret[0] = v.get()) == null
                    ? new WeakReference<>((T) (ret[0] = source.get()))
                    : v
        );

        return (T) ret[0];
    }

    static class WeakWrapper<T> extends WeakReference<T> {
        final int refHashCode;

        public WeakWrapper(T referent, ReferenceQueue<T> queue) {
            super(referent, queue);
            this.refHashCode = referent.hashCode();
        }

        @Override
        public int hashCode() {
            return refHashCode;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (obj == null || getClass() != obj.getClass()) return false;

            var other = (WeakWrapper<?>) obj;
            var thisReferent = this.get();
            var otherReferent = other.get();
            return thisReferent != null && otherReferent != null && Objects.equals(thisReferent, otherReferent);
        }
    }
}