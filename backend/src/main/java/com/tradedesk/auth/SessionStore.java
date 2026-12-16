package com.tradedesk.auth;

import java.time.Duration;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Sessions live in Redis so a backend restart (or a second instance) keeps users logged in. */
@Component
public class SessionStore {

    // Angel tokens are valid for the trading day; re-login after that
    static final Duration TTL = Duration.ofHours(12);

    private final StringRedisTemplate redis;
    private final JsonMapper json;

    public SessionStore(StringRedisTemplate redis, JsonMapper json) {
        this.redis = redis;
        this.json = json;
    }

    public void save(UserSession s) {
        redis.opsForValue().set(key(s.id()), json.writeValueAsString(s), TTL);
    }

    public Optional<UserSession> find(String id) {
        String raw = redis.opsForValue().get(key(id));
        return raw == null ? Optional.empty() : Optional.of(json.readValue(raw, UserSession.class));
    }

    public void delete(String id) {
        redis.delete(key(id));
    }

    private static String key(String id) {
        return "session:" + id;
    }
}
