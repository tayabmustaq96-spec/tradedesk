package com.tradedesk.broker;

import java.math.BigDecimal;

/** time is epoch seconds (UTC). */
public record Candle(long time, BigDecimal open, BigDecimal high, BigDecimal low, BigDecimal close, long volume) {}
