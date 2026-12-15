package com.example.floodmonitor.security;

import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;

@Service
public class AuditLogService {

    private static final int MAX_ENTRIES = 200;
    private final Deque<AuditEntry> entries = new ConcurrentLinkedDeque<>();

    public void record(String action, String resource, String details) {
        entries.addFirst(new AuditEntry(
                LocalDateTime.now(),
                SecurityContextHelper.currentUsername(),
                action,
                resource,
                details
        ));
        while (entries.size() > MAX_ENTRIES) {
            entries.pollLast();
        }
    }

    public List<AuditEntry> getEntries() {
        return new ArrayList<>(entries);
    }

    public void clear() {
        entries.clear();
    }
}
