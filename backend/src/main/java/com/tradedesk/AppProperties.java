package com.tradedesk;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * liveOrdersEnabled guards real-money orders: off by default so a dev run can never trade by accident.
 * allowedClientCodes (comma-separated) limits who may log in live with this server's Angel API key;
 * empty means anyone, which is only meant for local development.
 */
@ConfigurationProperties("app")
public record AppProperties(boolean liveOrdersEnabled, BigDecimal paperStartingCash, boolean cookieSecure,
        String allowedClientCodes) {

    public boolean mayLogInLive(String clientCode) {
        if (allowedClientCodes == null || allowedClientCodes.isBlank()) return true;
        Set<String> allowed = Arrays.stream(allowedClientCodes.split(",")).map(String::trim)
                .map(String::toUpperCase).collect(Collectors.toSet());
        return allowed.contains(clientCode.toUpperCase());
    }
}
