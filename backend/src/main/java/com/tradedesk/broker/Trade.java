package com.tradedesk.broker;

import java.math.BigDecimal;

public record Trade(String orderId, String tradeId, String symbol, String exchange, String side, String product,
        long quantity, BigDecimal price, String time) {}
