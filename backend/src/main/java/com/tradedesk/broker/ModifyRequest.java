package com.tradedesk.broker;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

public record ModifyRequest(
        @NotNull OrderType orderType,
        @Positive long quantity,
        @PositiveOrZero BigDecimal price,
        @PositiveOrZero BigDecimal triggerPrice) {

    public void validate() {
        if (orderType.needsPrice() && (price == null || price.signum() <= 0))
            throw new IllegalArgumentException(orderType + " order needs a price above 0");
        if (orderType.isStopLoss() && (triggerPrice == null || triggerPrice.signum() <= 0))
            throw new IllegalArgumentException(orderType + " order needs a trigger price above 0");
    }

    public BigDecimal priceOrZero() { return price == null ? BigDecimal.ZERO : price; }

    public BigDecimal triggerOrZero() { return triggerPrice == null ? BigDecimal.ZERO : triggerPrice; }
}
