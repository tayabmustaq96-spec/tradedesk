package com.tradedesk.broker;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

public record OrderRequest(
        @NotBlank @Pattern(regexp = "NSE|BSE") String exchange,
        @NotBlank String symbol,
        @NotBlank @Pattern(regexp = "\\d+") String token,
        @NotNull Side side,
        @NotNull OrderType orderType,
        @NotNull ProductType product,
        @Positive long quantity,
        @PositiveOrZero BigDecimal price,
        @PositiveOrZero BigDecimal triggerPrice) {

    /** Rules that depend on more than one field; annotations cover the rest. */
    public void validate() {
        if (orderType.needsPrice() && (price == null || price.signum() <= 0))
            throw new IllegalArgumentException(orderType + " order needs a price above 0");
        if (orderType.isStopLoss() && (triggerPrice == null || triggerPrice.signum() <= 0))
            throw new IllegalArgumentException(orderType + " order needs a trigger price above 0");
    }

    public BigDecimal priceOrZero() { return price == null ? BigDecimal.ZERO : price; }

    public BigDecimal triggerOrZero() { return triggerPrice == null ? BigDecimal.ZERO : triggerPrice; }
}
