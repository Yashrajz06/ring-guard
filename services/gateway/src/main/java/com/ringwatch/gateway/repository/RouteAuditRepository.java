package com.ringwatch.gateway.repository;

import com.ringwatch.gateway.model.RouteAuditRecord;
import org.springframework.stereotype.Repository;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

@Repository
public class RouteAuditRepository {

    private static final int MAX_RECORDS = 500;
    private final Deque<RouteAuditRecord> records = new ArrayDeque<>(MAX_RECORDS);

    public synchronized void record(RouteAuditRecord entry) {
        if (records.size() >= MAX_RECORDS) {
            records.removeFirst();
        }
        records.addLast(entry);
    }

    public synchronized List<RouteAuditRecord> recent(int limit) {
        List<RouteAuditRecord> all = new ArrayList<>(records);
        int from = Math.max(0, all.size() - Math.max(1, limit));
        return List.copyOf(all.subList(from, all.size()));
    }

    public synchronized void clear() {
        records.clear();
    }
}

