package com.tradedesk.broker.paper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tradedesk.AppProperties;
import com.tradedesk.auth.UserSession;
import com.tradedesk.broker.BrokerException;
import com.tradedesk.broker.Instrument;
import com.tradedesk.broker.InstrumentCatalog;
import com.tradedesk.broker.Mode;
import com.tradedesk.broker.OrderRequest;
import com.tradedesk.broker.OrderType;
import com.tradedesk.broker.ProductType;
import com.tradedesk.broker.Side;
import java.math.BigDecimal;
import java.util.Random;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PaperBrokerTest {

    static final Instrument SBIN = new Instrument("NSE", "SBIN-EQ", "3045");
    final UserSession user = new UserSession("s1", Mode.PAPER, "DEMO", "Paper", null, null, null);
    PriceSimulator prices;
    PaperBroker broker;

    @BeforeEach
    void setUp() {
        prices = new PriceSimulator(new Random(1));
        prices.setPrice(SBIN, new BigDecimal("800.00"));
        broker = new PaperBroker(prices, new InstrumentCatalog(tools.jackson.databind.json.JsonMapper.builder().build(), "unused", ""), new AppProperties(false, new BigDecimal("100000"), false, ""));
    }

    OrderRequest order(Side side, OrderType type, ProductType product, long qty, String price, String trigger) {
        return new OrderRequest("NSE", "SBIN-EQ", "3045", side, type, product, qty,
                price == null ? null : new BigDecimal(price), trigger == null ? null : new BigDecimal(trigger));
    }

    @Test
    void marketBuyFillsAtLastPriceAndMovesCashIntoHoldings() {
        broker.placeOrder(user, order(Side.BUY, OrderType.MARKET, ProductType.DELIVERY, 10, null, null));

        assertThat(broker.orders(user).get(0).status()).isEqualTo("complete");
        assertThat(broker.funds(user).availableCash()).isEqualByComparingTo("92000");
        var h = broker.holdings(user).get(0);
        assertThat(h.quantity()).isEqualTo(10);
        assertThat(h.avgPrice()).isEqualByComparingTo("800");
        assertThat(broker.trades(user)).hasSize(1);
    }

    @Test
    void limitBuyWaitsUntilPriceFallsToLimit() {
        broker.placeOrder(user, order(Side.BUY, OrderType.LIMIT, ProductType.DELIVERY, 5, "790", null));
        assertThat(broker.orders(user).get(0).status()).isEqualTo("open");

        prices.setPrice(SBIN, new BigDecimal("789.50"));
        broker.matchOpenOrders();

        var o = broker.orders(user).get(0);
        assertThat(o.status()).isEqualTo("complete");
        assertThat(o.avgPrice()).isEqualByComparingTo("789.50"); // filled at the better market price
    }

    @Test
    void stopLossSellTriggersOnlyWhenPriceDropsToTrigger() {
        broker.placeOrder(user, order(Side.BUY, OrderType.MARKET, ProductType.DELIVERY, 10, null, null));
        broker.placeOrder(user, order(Side.SELL, OrderType.STOPLOSS_MARKET, ProductType.DELIVERY, 10, null, "780"));
        assertThat(broker.orders(user).get(0).status()).isEqualTo("trigger pending");

        prices.setPrice(SBIN, new BigDecimal("779.95"));
        broker.matchOpenOrders();

        assertThat(broker.orders(user).get(0).status()).isEqualTo("complete");
        assertThat(broker.holdings(user)).isEmpty();
    }

    @Test
    void cannotSellMoreThanHeldOrBuyMoreThanCash() {
        assertThatThrownBy(() -> broker.placeOrder(user, order(Side.SELL, OrderType.MARKET, ProductType.DELIVERY, 1, null, null)))
                .isInstanceOf(BrokerException.class).hasMessageContaining("you hold 0");
        assertThatThrownBy(() -> broker.placeOrder(user, order(Side.BUY, OrderType.MARKET, ProductType.DELIVERY, 1000, null, null)))
                .isInstanceOf(BrokerException.class).hasMessageContaining("Insufficient funds");
        assertThat(broker.orders(user)).allMatch(o -> o.status().equals("rejected"));
    }

    @Test
    void intradayRoundTripBooksRealisedProfit() {
        broker.placeOrder(user, order(Side.BUY, OrderType.MARKET, ProductType.INTRADAY, 10, null, null));
        prices.setPrice(SBIN, new BigDecimal("810.00"));
        broker.placeOrder(user, order(Side.SELL, OrderType.MARKET, ProductType.INTRADAY, 10, null, null));

        var p = broker.positions(user).get(0);
        assertThat(p.netQty()).isZero();
        assertThat(p.realised()).isEqualByComparingTo("100");
        assertThat(p.unrealised()).isEqualByComparingTo("0");
        assertThat(broker.funds(user).availableCash()).isEqualByComparingTo("100100");
    }

    @Test
    void openOrderCanBeCancelledButCompletedOrderCannot() {
        String open = broker.placeOrder(user, order(Side.BUY, OrderType.LIMIT, ProductType.DELIVERY, 1, "700", null));
        String done = broker.placeOrder(user, order(Side.BUY, OrderType.MARKET, ProductType.DELIVERY, 1, null, null));

        broker.cancelOrder(user, open);

        assertThat(broker.orders(user).stream().filter(o -> o.orderId().equals(open)).findFirst().get().status())
                .isEqualTo("cancelled");
        assertThatThrownBy(() -> broker.cancelOrder(user, done)).hasMessageContaining("complete");
    }

    @Test
    void candlesEndAtTheLivePrice() {
        var candles = prices.candles(SBIN, com.tradedesk.broker.Interval.FIVE_MINUTE);
        assertThat(candles).hasSize(300);
        assertThat(candles.get(299).close()).isEqualByComparingTo("800.00");
        assertThat(candles).allMatch(c -> c.high().compareTo(c.low()) >= 0);
    }

    @Test
    void unknownStockIsRefusedWhileStockListIsNotLoaded() {
        assertThatThrownBy(() -> broker.placeOrder(user, new OrderRequest("NSE", "XYZ-EQ", "999999", Side.BUY,
                OrderType.MARKET, ProductType.DELIVERY, 1, null, null))).hasMessageContaining("still loading");
    }
}
