package com.tradedesk.broker.angel;

import com.tradedesk.auth.UserSession;
import com.tradedesk.broker.Broker;
import com.tradedesk.broker.BrokerException;
import com.tradedesk.broker.Candle;
import com.tradedesk.broker.Funds;
import com.tradedesk.broker.Holding;
import com.tradedesk.broker.Instrument;
import com.tradedesk.broker.InstrumentCatalog;
import com.tradedesk.broker.Interval;
import com.tradedesk.broker.Mode;
import com.tradedesk.broker.ModifyRequest;
import com.tradedesk.broker.Order;
import com.tradedesk.broker.OrderRequest;
import com.tradedesk.broker.Position;
import com.tradedesk.broker.Profile;
import com.tradedesk.broker.Quote;
import com.tradedesk.broker.Trade;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
public class AngelBroker implements Broker {

    private static final String BASE = "/rest/secure/angelbroking";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter ANGEL_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    // Angel rate-limits candle calls hard (a few per second); a short cache absorbs chart reloads
    private static final Duration CANDLE_TTL = Duration.ofSeconds(30);

    private final AngelClient angel;
    private final StringRedisTemplate redis;
    private final JsonMapper json;
    private final InstrumentCatalog catalog;
    private final ShortCache<JsonNode> cache = new ShortCache<>(java.time.Clock.systemUTC());

    public AngelBroker(AngelClient angel, StringRedisTemplate redis, JsonMapper json, InstrumentCatalog catalog) {
        this.catalog = catalog;
        this.angel = angel;
        this.redis = redis;
        this.json = json;
    }

    @Override
    public Mode mode() {
        return Mode.LIVE;
    }

    /** Logs in with client code + PIN + TOTP. Returns the raw tokens; caller builds the session. */
    public JsonNode login(String clientCode, String pin, String totp) {
        return angel.post("/rest/auth/angelbroking/user/v1/loginByPassword",
                Map.of("clientcode", clientCode, "password", pin, "totp", totp), null);
    }

    public void logout(UserSession s) {
        angel.post(BASE + "/user/v1/logout", Map.of("clientcode", s.clientCode()), s.jwtToken());
    }

    @Override
    public Profile profile(UserSession s) {
        return AngelMapper.profile(account(s, "/user/v1/getProfile", Duration.ofMinutes(1)));
    }

    @Override
    public Funds funds(UserSession s) {
        return AngelMapper.funds(account(s, "/user/v1/getRMS", Duration.ofSeconds(3)));
    }

    @Override
    public List<Holding> holdings(UserSession s) {
        return AngelMapper.list(account(s, "/portfolio/v1/getHolding", Duration.ofSeconds(3)), AngelMapper::holding);
    }

    @Override
    public List<Position> positions(UserSession s) {
        return AngelMapper.list(account(s, "/order/v1/getPosition", Duration.ofSeconds(2)), AngelMapper::position);
    }

    @Override
    public List<Order> orders(UserSession s) {
        return AngelMapper.list(account(s, "/order/v1/getOrderBook", Duration.ofSeconds(2)), AngelMapper::order);
    }

    @Override
    public List<Trade> trades(UserSession s) {
        return AngelMapper.list(account(s, "/order/v1/getTradeBook", Duration.ofSeconds(3)), AngelMapper::trade);
    }

    @Override
    public String placeOrder(UserSession s, OrderRequest r) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("variety", r.orderType().isStopLoss() ? "STOPLOSS" : "NORMAL");
        body.put("tradingsymbol", r.symbol());
        body.put("symboltoken", r.token());
        body.put("transactiontype", r.side().name());
        body.put("exchange", r.exchange());
        body.put("ordertype", r.orderType().name());
        body.put("producttype", r.product().name());
        body.put("duration", "DAY");
        body.put("price", r.orderType().needsPrice() ? r.priceOrZero().toPlainString() : "0");
        body.put("triggerprice", r.triggerOrZero().toPlainString());
        body.put("squareoff", "0");
        body.put("stoploss", "0");
        body.put("quantity", String.valueOf(r.quantity()));
        JsonNode placed;
        try {
            placed = angel.post(BASE + "/order/v1/placeOrder", body, s.jwtToken());
        } finally {
            accountChanged(s);
        }
        String id = AngelMapper.str(placed, "orderid");
        if (id.isEmpty()) throw new BrokerException("Angel One accepted the request but returned no order id");
        return id;
    }

    @Override
    public void modifyOrder(UserSession s, String orderId, ModifyRequest r) {
        // Angel's modify needs the instrument fields again; take them from the existing order
        Order o = orders(s).stream().filter(x -> x.orderId().equals(orderId)).findFirst()
                .orElseThrow(() -> new BrokerException("Order " + orderId + " not found"));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("variety", o.variety());
        body.put("orderid", orderId);
        body.put("ordertype", r.orderType().name());
        body.put("producttype", o.product());
        body.put("duration", "DAY");
        body.put("price", r.orderType().needsPrice() ? r.priceOrZero().toPlainString() : "0");
        body.put("triggerprice", r.triggerOrZero().toPlainString());
        body.put("quantity", String.valueOf(r.quantity()));
        body.put("tradingsymbol", o.symbol());
        body.put("symboltoken", o.token());
        body.put("exchange", o.exchange());
        try {
            angel.post(BASE + "/order/v1/modifyOrder", body, s.jwtToken());
        } finally {
            accountChanged(s);
        }
    }

    @Override
    public void cancelOrder(UserSession s, String orderId) {
        String variety = orders(s).stream().filter(x -> x.orderId().equals(orderId)).map(Order::variety)
                .findFirst().orElse("NORMAL");
        try {
            angel.post(BASE + "/order/v1/cancelOrder", Map.of("variety", variety, "orderid", orderId), s.jwtToken());
        } finally {
            accountChanged(s);
        }
    }

    /** Account reads go through a short per-user cache to stay under Angel's per-second limits. */
    private JsonNode account(UserSession s, String path, Duration ttl) {
        return cache.get(s.clientCode() + "|" + path, ttl, () -> angel.get(BASE + path, s.jwtToken()));
    }

    /** After an order action, show fresh data on the next read. */
    private void accountChanged(UserSession s) {
        cache.evictPrefix(s.clientCode() + "|");
    }

    @Override
    public List<Quote> quotes(UserSession s, List<Instrument> instruments) {
        if (instruments.isEmpty()) return List.of();
        Map<String, List<String>> byExchange = instruments.stream().collect(Collectors.groupingBy(
                Instrument::exchange, Collectors.mapping(Instrument::token, Collectors.toList())));
        JsonNode data = angel.post(BASE + "/market/v1/quote", Map.of("mode", "FULL", "exchangeTokens", byExchange),
                s.jwtToken());
        return AngelMapper.list(data.path("fetched"), AngelMapper::quote);
    }

    @Override
    public List<Candle> candles(UserSession s, String exchange, String token, Interval interval) {
        String key = "candles:" + exchange + ":" + token + ":" + interval;
        String cached = redis.opsForValue().get(key);
        if (cached != null) return json.readValue(cached, new TypeReference<List<Candle>>() {});

        LocalDateTime to = LocalDateTime.now(IST);
        LocalDateTime from = to.minusDays(Math.min(interval.defaultDays, interval.maxDays));
        JsonNode data = angel.post(BASE + "/historical/v1/getCandleData", Map.of("exchange", exchange,
                "symboltoken", token, "interval", interval.name(), "fromdate", from.format(ANGEL_TIME),
                "todate", to.format(ANGEL_TIME)), s.jwtToken());
        List<Candle> candles = AngelMapper.list(data, AngelMapper::candle);
        redis.opsForValue().set(key, json.writeValueAsString(candles), CANDLE_TTL);
        return candles;
    }

    @Override
    public List<Instrument> search(UserSession s, String exchange, String query) {
        if (catalog.isLoaded()) return catalog.search(query); // local list: instant and no rate limit
        JsonNode data = angel.post(BASE + "/order/v1/searchScrip", Map.of("exchange", exchange, "searchscrip", query),
                s.jwtToken());
        return AngelMapper.list(data, AngelMapper::instrument).stream().limit(25).toList();
    }
}
