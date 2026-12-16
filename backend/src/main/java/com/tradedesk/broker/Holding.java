package com.tradedesk.broker;

import java.math.BigDecimal;

public record Holding(String symbol, String exchange, String token, String isin, long quantity,
        BigDecimal avgPrice, BigDecimal ltp, BigDecimal close, BigDecimal pnl, BigDecimal pnlPct) {}
