package com.tradedesk.broker;

import java.math.BigDecimal;

public record Funds(BigDecimal availableCash, BigDecimal net, BigDecimal utilised, BigDecimal collateral,
        BigDecimal m2mRealised, BigDecimal m2mUnrealised) {}
