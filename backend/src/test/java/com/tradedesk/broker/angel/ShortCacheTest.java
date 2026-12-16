package com.tradedesk.broker.angel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tradedesk.broker.BrokerException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class ShortCacheTest {

    static final Duration TTL = Duration.ofSeconds(2);

    /** A clock the test moves by hand. */
    static final class TestClock extends Clock {
        long millis = 1_000_000;

        @Override public long millis() { return millis; }
        @Override public Instant instant() { return Instant.ofEpochMilli(millis); }
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
    }

    final TestClock clock = new TestClock();
    final ShortCache<String> cache = new ShortCache<>(clock);
    final AtomicInteger calls = new AtomicInteger();

    String fetch() {
        return "v" + calls.incrementAndGet();
    }

    @Test
    void reusesValueUntilItExpires() {
        assertThat(cache.get("A|orders", TTL, this::fetch)).isEqualTo("v1");
        clock.millis += 1_500;
        assertThat(cache.get("A|orders", TTL, this::fetch)).isEqualTo("v1");
        clock.millis += 600;
        assertThat(cache.get("A|orders", TTL, this::fetch)).isEqualTo("v2");
    }

    @Test
    void servesLastGoodValueWhenRateLimitedButRethrowsOtherErrors() {
        cache.get("A|orders", TTL, this::fetch);
        clock.millis += 5_000;
        assertThat(cache.get("A|orders", TTL, () -> {
            throw new BrokerException("Angel One (HTTP 403): Access denied because of exceeding access rate");
        })).isEqualTo("v1");
        assertThatThrownBy(() -> cache.get("A|orders", TTL, () -> { throw new BrokerException("Angel One: Invalid order"); }))
                .hasMessageContaining("Invalid order");
    }

    @Test
    void rateLimitWithNothingCachedStillFails() {
        assertThatThrownBy(() -> cache.get("A|orders", TTL, () -> { throw new BrokerException("exceeding access rate"); }))
                .isInstanceOf(BrokerException.class);
    }

    @Test
    void evictingOneUserLeavesOthers() {
        cache.get("A|orders", TTL, this::fetch);
        cache.get("B|orders", TTL, this::fetch);
        cache.evictPrefix("A|");
        assertThat(cache.get("A|orders", TTL, this::fetch)).isEqualTo("v3");
        assertThat(cache.get("B|orders", TTL, this::fetch)).isEqualTo("v2");
    }
}
