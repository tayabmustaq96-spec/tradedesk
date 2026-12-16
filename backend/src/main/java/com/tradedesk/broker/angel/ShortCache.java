package com.tradedesk.broker.angel;

import com.tradedesk.broker.BrokerException;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Keeps Angel replies for a few seconds so polling panels and duplicate requests share one call.
 * Angel allows about one call per second per account on order book, positions and holdings.
 * Concurrent callers for the same key wait for a single fetch. When Angel answers "exceeding access
 * rate", the last good reply is served instead of an error.
 * shortcut: in-memory, per backend instance; move to Redis if several instances share one Angel account.
 */
final class ShortCache<T> {

    private record Entry<T>(long fetchedAt, T value) {}

    private final Clock clock;
    private final Map<String, Entry<T>> entries = new ConcurrentHashMap<>();
    private final Map<String, Object> locks = new ConcurrentHashMap<>();

    ShortCache(Clock clock) {
        this.clock = clock;
    }

    T get(String key, Duration ttl, Supplier<T> fetch) {
        Entry<T> e = entries.get(key);
        if (fresh(e, ttl)) return e.value();
        synchronized (locks.computeIfAbsent(key, k -> new Object())) {
            e = entries.get(key);
            if (fresh(e, ttl)) return e.value();
            try {
                T value = fetch.get();
                entries.put(key, new Entry<>(clock.millis(), value));
                return value;
            } catch (BrokerException ex) {
                if (e != null && isRateLimit(ex)) return e.value();
                throw ex;
            }
        }
    }

    /** Drops every entry whose key starts with prefix, e.g. after an order changes the account. */
    void evictPrefix(String prefix) {
        entries.keySet().removeIf(k -> k.startsWith(prefix));
    }

    private boolean fresh(Entry<T> e, Duration ttl) {
        return e != null && clock.millis() - e.fetchedAt() < ttl.toMillis();
    }

    static boolean isRateLimit(BrokerException ex) {
        String m = ex.getMessage();
        return m != null && m.toLowerCase().contains("access rate");
    }
}
