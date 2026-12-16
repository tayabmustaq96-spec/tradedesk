package com.tradedesk.broker;

import com.tradedesk.auth.UserSession;
import java.util.List;

/**
 * Everything the app needs from a broker, in the app's own types.
 * AngelBroker talks to Angel One SmartAPI; PaperBroker simulates it so the app runs without real money.
 */
public interface Broker {

    Mode mode();

    Profile profile(UserSession s);

    Funds funds(UserSession s);

    List<Holding> holdings(UserSession s);

    List<Position> positions(UserSession s);

    List<Order> orders(UserSession s);

    List<Trade> trades(UserSession s);

    /** Returns the broker's order id. */
    String placeOrder(UserSession s, OrderRequest r);

    void modifyOrder(UserSession s, String orderId, ModifyRequest r);

    void cancelOrder(UserSession s, String orderId);

    List<Quote> quotes(UserSession s, List<Instrument> instruments);

    List<Candle> candles(UserSession s, String exchange, String token, Interval interval);

    List<Instrument> search(UserSession s, String exchange, String query);
}
