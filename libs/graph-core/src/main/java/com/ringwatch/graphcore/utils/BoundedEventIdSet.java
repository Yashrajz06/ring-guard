package com.ringwatch.graphcore.utils;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * FIFO-bounded set of recent {@code eventId}s used to keep event ingestion and Kafka replay
 * idempotent without unbounded memory growth (spec §8.8).
 */
public final class BoundedEventIdSet {

    private final int maxSize;
    private final Set<String> set;

    public BoundedEventIdSet(int maxSize) {
        if (maxSize < 1) {
            throw new IllegalArgumentException("maxSize must be >= 1");
        }
        this.maxSize = maxSize;
        this.set = Collections.newSetFromMap(new LinkedHashMap<>(Math.min(maxSize, 1024), 0.75f, false) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                return size() > BoundedEventIdSet.this.maxSize;
            }
        });
    }

    /** Returns {@code true} if {@code eventId} was newly added, {@code false} if already present. */
    public boolean markSeen(String eventId) {
        Objects.requireNonNull(eventId, "eventId");
        return set.add(eventId);
    }

    public boolean contains(String eventId) {
        return set.contains(eventId);
    }

    public int size() {
        return set.size();
    }

    public void clear() {
        set.clear();
    }

    public void loadAll(Collection<String> eventIds) {
        set.clear();
        for (String id : eventIds) {
            markSeen(id);
        }
    }

    public List<String> snapshot() {
        return List.copyOf(set);
    }
}

