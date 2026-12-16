package com.tradedesk.broker;

import java.math.BigDecimal;

public record Quote(String exchange, String token, String symbol, BigDecimal ltp, BigDecimal open, BigDecimal high,
        BigDecimal low, BigDecimal close, BigDecimal change, BigDecimal changePct) {}
