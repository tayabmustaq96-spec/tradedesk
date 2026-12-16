package com.tradedesk.broker;

public enum OrderType { MARKET, LIMIT, STOPLOSS_LIMIT, STOPLOSS_MARKET;

    public boolean needsPrice() { return this == LIMIT || this == STOPLOSS_LIMIT; }

    public boolean isStopLoss() { return this == STOPLOSS_LIMIT || this == STOPLOSS_MARKET; }
}
