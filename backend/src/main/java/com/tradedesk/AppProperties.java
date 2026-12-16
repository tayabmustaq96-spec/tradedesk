package com.tradedesk;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** liveOrdersEnabled guards real-money orders: off by default so a dev run can never trade by accident. */
@ConfigurationProperties("app")
public record AppProperties(boolean liveOrdersEnabled, BigDecimal paperStartingCash, boolean cookieSecure) {}
