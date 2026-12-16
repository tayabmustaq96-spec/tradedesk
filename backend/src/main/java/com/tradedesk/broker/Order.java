package com.tradedesk.broker;

import java.math.BigDecimal;

/** status uses Angel's vocabulary: open, trigger pending, complete, cancelled, rejected. */
public record Order(String orderId, String symbol, String exchange, String token, String side, String orderType,
        String product, String variety, long quantity, long filledQty, BigDecimal price, BigDecimal triggerPrice,
        BigDecimal avgPrice, String status, String message, String time) {}
