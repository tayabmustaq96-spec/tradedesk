package com.tradedesk.broker;

import java.math.BigDecimal;

public record Position(String symbol, String exchange, String token, String product, long netQty,
        long buyQty, long sellQty, BigDecimal buyAvg, BigDecimal sellAvg, BigDecimal ltp,
        BigDecimal realised, BigDecimal unrealised, BigDecimal pnl) {}
