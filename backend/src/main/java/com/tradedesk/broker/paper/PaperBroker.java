package com.tradedesk.broker.paper;

import com.tradedesk.AppProperties;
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
import com.tradedesk.broker.OrderType;
import com.tradedesk.broker.Position;
import com.tradedesk.broker.ProductType;
import com.tradedesk.broker.Profile;
import com.tradedesk.broker.Quote;
import com.tradedesk.broker.Side;
import com.tradedesk.broker.Trade;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Simulated broker: market orders fill at the last price, limit and stop-loss orders fill when the
 * simulated price crosses them. Each client code gets its own account.
 * shortcut: accounts live in memory and reset when the backend restarts; persist them in Postgres if needed.
 */
@Component
public class PaperBroker implements Broker {

    static final String OPEN = "open", TRIGGER_PENDING = "trigger pending", COMPLETE = "complete",
            CANCELLED = "cancelled", REJECTED = "rejected";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd-MMM-yyyy HH:mm:ss");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final PriceSimulator prices;
    private final InstrumentCatalog catalog;
    private final BigDecimal startingCash;
    private final Map<String, Account> accounts = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong(1000);

    public PaperBroker(PriceSimulator prices, InstrumentCatalog catalog, AppProperties props) {
        this.prices = prices;
        this.catalog = catalog;
        this.startingCash = props.paperStartingCash();
    }

    @Override
    public Mode mode() {
        return Mode.PAPER;
    }

    @Scheduled(fixedRate = 1000)
    public void onTick() {
        prices.tick();
        matchOpenOrders();
    }

    void matchOpenOrders() {
        for (Account a : accounts.values()) {
            synchronized (a) {
                for (PaperOrder o : a.orders) if (o.isWorking()) tryFill(a, o);
            }
        }
    }

    @Override
    public Profile profile(UserSession s) {
        return new Profile(s.clientCode(), s.name(), "", "", "PAPER", List.of("NSE"),
                List.of("DELIVERY", "INTRADAY"), LocalDateTime.now().format(TIME));
    }

    @Override
    public Funds funds(UserSession s) {
        Account a = account(s);
        synchronized (a) {
            BigDecimal realised = BigDecimal.ZERO, unrealised = BigDecimal.ZERO;
            for (Position p : positionsOf(a)) {
                realised = realised.add(p.realised());
                unrealised = unrealised.add(p.unrealised());
            }
            return new Funds(a.cash, a.cash, BigDecimal.ZERO, BigDecimal.ZERO, realised, unrealised);
        }
    }

    @Override
    public List<Holding> holdings(UserSession s) {
        Account a = account(s);
        synchronized (a) {
            List<Holding> out = new ArrayList<>();
            a.holdings.values().forEach(lot -> {
                Instrument i = lot.instrument;
                BigDecimal ltp = prices.ltp(i);
                BigDecimal pnl = ltp.subtract(lot.avg).multiply(BigDecimal.valueOf(lot.qty)).setScale(2, RoundingMode.HALF_UP);
                BigDecimal pct = ltp.subtract(lot.avg).multiply(HUNDRED).divide(lot.avg, 2, RoundingMode.HALF_UP);
                out.add(new Holding(i.symbol(), i.exchange(), i.token(), "", lot.qty, money(lot.avg), ltp,
                        prices.prevClose(i), pnl, pct));
            });
            return out;
        }
    }

    @Override
    public List<Position> positions(UserSession s) {
        Account a = account(s);
        synchronized (a) {
            return positionsOf(a);
        }
    }

    private List<Position> positionsOf(Account a) {
        List<Position> out = new ArrayList<>();
        a.intraday.values().forEach(g -> {
            BigDecimal ltp = prices.ltp(g.instrument);
            BigDecimal buyAvg = avg(g.buyValue, g.buyQty), sellAvg = avg(g.sellValue, g.sellQty);
            long net = g.buyQty - g.sellQty;
            BigDecimal realised = sellAvg.subtract(buyAvg).multiply(BigDecimal.valueOf(Math.min(g.buyQty, g.sellQty)));
            BigDecimal unrealised = net > 0 ? ltp.subtract(buyAvg).multiply(BigDecimal.valueOf(net))
                    : net < 0 ? sellAvg.subtract(ltp).multiply(BigDecimal.valueOf(-net)) : BigDecimal.ZERO;
            out.add(new Position(g.instrument.symbol(), g.instrument.exchange(), g.instrument.token(), ProductType.INTRADAY.name(),
                    net, g.buyQty, g.sellQty, money(buyAvg), money(sellAvg), ltp, money(realised), money(unrealised),
                    money(realised.add(unrealised))));
        });
        return out;
    }

    @Override
    public List<Order> orders(UserSession s) {
        Account a = account(s);
        synchronized (a) {
            return a.orders.reversed().stream().map(PaperOrder::view).toList();
        }
    }

    @Override
    public List<Trade> trades(UserSession s) {
        Account a = account(s);
        synchronized (a) {
            return List.copyOf(a.trades.reversed());
        }
    }

    @Override
    public String placeOrder(UserSession s, OrderRequest r) {
        Instrument inst = resolve(r.exchange(), r.token());
        Account a = account(s);
        synchronized (a) {
            PaperOrder o = new PaperOrder("P" + ids.incrementAndGet(), inst, r.side(), r.orderType(), r.product(),
                    r.quantity(), r.priceOrZero(), r.triggerOrZero());
            a.orders.add(o);
            String reason = precheck(a, o);
            if (reason != null) {
                o.reject(reason);
                throw new BrokerException(reason);
            }
            tryFill(a, o);
            return o.id;
        }
    }

    @Override
    public void modifyOrder(UserSession s, String orderId, ModifyRequest r) {
        Account a = account(s);
        synchronized (a) {
            PaperOrder o = working(a, orderId);
            o.type = r.orderType();
            o.qty = r.quantity();
            o.price = r.priceOrZero();
            o.trigger = r.triggerOrZero();
            o.status = o.type.isStopLoss() ? TRIGGER_PENDING : OPEN;
            String reason = precheck(a, o);
            if (reason != null) {
                o.reject(reason);
                throw new BrokerException(reason);
            }
            tryFill(a, o);
        }
    }

    @Override
    public void cancelOrder(UserSession s, String orderId) {
        Account a = account(s);
        synchronized (a) {
            working(a, orderId).status = CANCELLED;
        }
    }

    @Override
    public List<Quote> quotes(UserSession s, List<Instrument> instruments) {
        return instruments.stream().map(i -> lookup(i.exchange(), i.token())).flatMap(Optional::stream)
                .map(prices::quote).toList();
    }

    @Override
    public List<Candle> candles(UserSession s, String exchange, String token, Interval interval) {
        return prices.candles(resolve(exchange, token), interval);
    }

    @Override
    public List<Instrument> search(UserSession s, String exchange, String query) {
        if (catalog.isLoaded()) return catalog.search(query);
        String q = query.trim().toUpperCase(java.util.Locale.ROOT);
        return PriceSimulator.STARTING_PRICES.keySet().stream().filter(i -> i.symbol().contains(q)).toList();
    }

    /** Any listed NSE/BSE stock can be paper traded; it starts ticking on first use. */
    private Optional<Instrument> lookup(String exchange, String token) {
        return catalog.find(exchange, token)
                .or(() -> PriceSimulator.STARTING_PRICES.keySet().stream()
                        .filter(i -> i.exchange().equals(exchange) && i.token().equals(token)).findFirst())
                .map(prices::track);
    }

    private Instrument resolve(String exchange, String token) {
        return lookup(exchange, token).orElseThrow(() -> new BrokerException(catalog.isLoaded()
                ? "Unknown stock " + exchange + ":" + token
                : "The stock list is still loading, try again in a few seconds"));
    }

    // ---- order engine (callers hold the account lock) ----

    /** Returns why the order cannot be accepted, or null. Mirrors a broker's risk check. */
    private String precheck(Account a, PaperOrder o) {
        if (o.side == Side.BUY) {
            BigDecimal est = o.type.needsPrice() ? o.price : prices.ltp(o.instrument);
            BigDecimal cost = est.multiply(BigDecimal.valueOf(o.qty));
            if (cost.compareTo(a.cash) > 0)
                return "Insufficient funds: need " + money(cost) + ", available " + money(a.cash);
        } else if (o.product == ProductType.DELIVERY) {
            Lot lot = a.holdings.get(PriceSimulator.key(o.instrument));
            long held = lot == null ? 0 : lot.qty;
            long pendingSells = a.orders.stream().filter(x -> x != o && x.isWorking() && x.side == Side.SELL
                    && x.product == ProductType.DELIVERY && x.instrument.equals(o.instrument)).mapToLong(x -> x.qty).sum();
            if (o.qty > held - pendingSells)
                return "Cannot sell " + o.qty + " " + o.instrument.symbol() + ": you hold " + (held - pendingSells)
                        + " free shares";
        }
        return null;
    }

    private void tryFill(Account a, PaperOrder o) {
        BigDecimal ltp = prices.ltp(o.instrument);
        boolean buy = o.side == Side.BUY;
        if (TRIGGER_PENDING.equals(o.status)) {
            if (buy ? ltp.compareTo(o.trigger) < 0 : ltp.compareTo(o.trigger) > 0) return;
            o.status = OPEN;
        }
        boolean marketable = switch (o.type) {
            case MARKET, STOPLOSS_MARKET -> true;
            case LIMIT, STOPLOSS_LIMIT -> buy ? ltp.compareTo(o.price) <= 0 : ltp.compareTo(o.price) >= 0;
        };
        if (marketable) execute(a, o, ltp); // ltp is at or better than the limit price here
    }

    private void execute(Account a, PaperOrder o, BigDecimal price) {
        String token = PriceSimulator.key(o.instrument); // holdings and positions are keyed by exchange:token
        BigDecimal value = price.multiply(BigDecimal.valueOf(o.qty));
        if (o.side == Side.BUY && value.compareTo(a.cash) > 0) {
            o.reject("Insufficient funds at fill time");
            return;
        }
        if (o.product == ProductType.DELIVERY) {
            Lot lot = a.holdings.computeIfAbsent(token, t -> new Lot(o.instrument));
            if (o.side == Side.BUY) {
                lot.avg = lot.avg.multiply(BigDecimal.valueOf(lot.qty)).add(value)
                        .divide(BigDecimal.valueOf(lot.qty + o.qty), 4, RoundingMode.HALF_UP);
                lot.qty += o.qty;
            } else {
                if (lot.qty < o.qty) {
                    o.reject("Not enough shares at fill time");
                    if (lot.qty == 0) a.holdings.remove(token);
                    return;
                }
                lot.qty -= o.qty;
                if (lot.qty == 0) a.holdings.remove(token);
            }
        } else {
            Agg g = a.intraday.computeIfAbsent(token, t -> new Agg(o.instrument));
            if (o.side == Side.BUY) {
                g.buyQty += o.qty;
                g.buyValue = g.buyValue.add(value);
            } else {
                g.sellQty += o.qty;
                g.sellValue = g.sellValue.add(value);
            }
        }
        a.cash = o.side == Side.BUY ? a.cash.subtract(value) : a.cash.add(value);
        o.status = COMPLETE;
        o.filled = o.qty;
        o.avgPrice = price;
        a.trades.add(new Trade(o.id, "T" + ids.incrementAndGet(), o.instrument.symbol(), o.instrument.exchange(),
                o.side.name(), o.product.name(), o.qty, price, LocalDateTime.now().format(TIME)));
    }

    private PaperOrder working(Account a, String orderId) {
        PaperOrder o = a.orders.stream().filter(x -> x.id.equals(orderId)).findFirst()
                .orElseThrow(() -> new BrokerException("Order " + orderId + " not found"));
        if (!o.isWorking()) throw new BrokerException("Order " + orderId + " is " + o.status + " and cannot be changed");
        return o;
    }

    private Account account(UserSession s) {
        return accounts.computeIfAbsent(s.clientCode(), c -> new Account(startingCash));
    }

    private static BigDecimal avg(BigDecimal value, long qty) {
        return qty == 0 ? BigDecimal.ZERO : value.divide(BigDecimal.valueOf(qty), 4, RoundingMode.HALF_UP);
    }

    private static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    // ---- state ----

    private static final class Account {
        BigDecimal cash;
        final List<PaperOrder> orders = new ArrayList<>();
        final List<Trade> trades = new ArrayList<>();
        final Map<String, Lot> holdings = new LinkedHashMap<>();
        final Map<String, Agg> intraday = new LinkedHashMap<>();

        Account(BigDecimal cash) {
            this.cash = cash;
        }
    }

    private static final class Lot {
        final Instrument instrument;
        long qty;
        BigDecimal avg = BigDecimal.ZERO;

        Lot(Instrument instrument) {
            this.instrument = instrument;
        }
    }

    /** Intraday position as running buy/sell totals; averages and P&L are derived from these. */
    private static final class Agg {
        final Instrument instrument;
        long buyQty, sellQty;
        BigDecimal buyValue = BigDecimal.ZERO, sellValue = BigDecimal.ZERO;

        Agg(Instrument instrument) {
            this.instrument = instrument;
        }
    }

    private static final class PaperOrder {
        final String id;
        final Instrument instrument;
        final Side side;
        final ProductType product;
        final String time = LocalDateTime.now().format(TIME);
        OrderType type;
        long qty, filled;
        BigDecimal price, trigger, avgPrice = BigDecimal.ZERO;
        String status, message = "";

        PaperOrder(String id, Instrument instrument, Side side, OrderType type, ProductType product, long qty,
                BigDecimal price, BigDecimal trigger) {
            this.id = id;
            this.instrument = instrument;
            this.side = side;
            this.type = type;
            this.product = product;
            this.qty = qty;
            this.price = price;
            this.trigger = trigger;
            this.status = type.isStopLoss() ? TRIGGER_PENDING : OPEN;
        }

        boolean isWorking() {
            return OPEN.equals(status) || TRIGGER_PENDING.equals(status);
        }

        void reject(String why) {
            status = REJECTED;
            message = why;
        }

        Order view() {
            return new Order(id, instrument.symbol(), instrument.exchange(), instrument.token(), side.name(),
                    type.name(), product.name(), type.isStopLoss() ? "STOPLOSS" : "NORMAL", qty, filled, price,
                    trigger, avgPrice, status, message, time);
        }
    }
}
