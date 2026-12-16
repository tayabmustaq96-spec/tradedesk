package com.tradedesk.api;

import com.tradedesk.AppProperties;
import com.tradedesk.audit.OrderAudit;
import com.tradedesk.audit.OrderAuditRepository;
import com.tradedesk.auth.SessionInterceptor;
import com.tradedesk.auth.UserSession;
import com.tradedesk.broker.Broker;
import com.tradedesk.broker.Candle;
import com.tradedesk.broker.Funds;
import com.tradedesk.broker.Holding;
import com.tradedesk.broker.Instrument;
import com.tradedesk.broker.Interval;
import com.tradedesk.broker.Mode;
import com.tradedesk.broker.ModifyRequest;
import com.tradedesk.broker.Order;
import com.tradedesk.broker.OrderRequest;
import com.tradedesk.broker.Position;
import com.tradedesk.broker.Profile;
import com.tradedesk.broker.Quote;
import com.tradedesk.broker.Trade;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** All trading endpoints; the session's mode picks the broker (Angel One or paper). */
@RestController
@RequestMapping("/api")
@Validated
public class TradingController {

    private static final String S = SessionInterceptor.ATTR;

    private final Map<Mode, Broker> brokers = new EnumMap<>(Mode.class);
    private final OrderAuditRepository audit;
    private final AppProperties props;

    public TradingController(List<Broker> all, OrderAuditRepository audit, AppProperties props) {
        all.forEach(b -> brokers.put(b.mode(), b));
        this.audit = audit;
        this.props = props;
    }

    private Broker broker(UserSession s) {
        return brokers.get(s.mode());
    }

    @GetMapping("/profile")
    public Profile profile(@RequestAttribute(S) UserSession s) {
        return broker(s).profile(s);
    }

    @GetMapping("/funds")
    public Funds funds(@RequestAttribute(S) UserSession s) {
        return broker(s).funds(s);
    }

    @GetMapping("/holdings")
    public List<Holding> holdings(@RequestAttribute(S) UserSession s) {
        return broker(s).holdings(s);
    }

    @GetMapping("/positions")
    public List<Position> positions(@RequestAttribute(S) UserSession s) {
        return broker(s).positions(s);
    }

    @GetMapping("/orders")
    public List<Order> orders(@RequestAttribute(S) UserSession s) {
        return broker(s).orders(s);
    }

    @GetMapping("/trades")
    public List<Trade> trades(@RequestAttribute(S) UserSession s) {
        return broker(s).trades(s);
    }

    @PostMapping("/orders")
    public Map<String, String> place(@RequestAttribute(S) UserSession s, @Valid @RequestBody OrderRequest r) {
        r.validate();
        guardLive(s);
        String id = audited(s, "PLACE", null, r.symbol(), r.side().name(), r.orderType().name(), r.quantity(),
                r.price(), () -> broker(s).placeOrder(s, r));
        return Map.of("orderId", id);
    }

    @PutMapping("/orders/{orderId}")
    public void modify(@RequestAttribute(S) UserSession s, @PathVariable String orderId,
            @Valid @RequestBody ModifyRequest r) {
        r.validate();
        guardLive(s);
        audited(s, "MODIFY", orderId, null, null, r.orderType().name(), r.quantity(), r.price(), () -> {
            broker(s).modifyOrder(s, orderId, r);
            return orderId;
        });
    }

    @DeleteMapping("/orders/{orderId}")
    public void cancel(@RequestAttribute(S) UserSession s, @PathVariable String orderId) {
        guardLive(s);
        audited(s, "CANCEL", orderId, null, null, null, null, null, () -> {
            broker(s).cancelOrder(s, orderId);
            return orderId;
        });
    }

    @PostMapping("/quotes")
    public List<Quote> quotes(@RequestAttribute(S) UserSession s,
            @RequestBody @Size(max = 50, message = "At most 50 symbols per request") List<@Valid Instrument> instruments) {
        return broker(s).quotes(s, instruments);
    }

    @GetMapping("/candles")
    public List<Candle> candles(@RequestAttribute(S) UserSession s, @RequestParam String exchange,
            @RequestParam String token, @RequestParam Interval interval) {
        return broker(s).candles(s, exchange, token, interval);
    }

    @GetMapping("/instruments/search")
    public List<Instrument> search(@RequestAttribute(S) UserSession s, @RequestParam(defaultValue = "NSE") String exchange,
            @RequestParam @Size(min = 2, max = 30) String q) {
        return broker(s).search(s, exchange, q);
    }

    @GetMapping("/audit")
    public List<OrderAudit> audit(@RequestAttribute(S) UserSession s) {
        return audit.findTop50ByClientCodeAndModeOrderByCreatedAtDesc(s.clientCode(), s.mode().name());
    }

    private void guardLive(UserSession s) {
        if (s.mode() == Mode.LIVE && !props.liveOrdersEnabled())
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Live orders are turned off. Set LIVE_ORDERS_ENABLED=true in backend/.env and restart to trade real money.");
    }

    /** Runs a broker action and records it in the audit table whether it succeeds or fails. */
    private String audited(UserSession s, String action, String orderId, String symbol, String side, String type,
            Long qty, BigDecimal price, Supplier<String> call) {
        OrderAudit a = new OrderAudit();
        a.clientCode = s.clientCode();
        a.mode = s.mode().name();
        a.action = action;
        a.orderId = orderId;
        a.symbol = symbol;
        a.side = side;
        a.orderType = type;
        a.quantity = qty;
        a.price = price;
        try {
            String id = call.get();
            a.orderId = id;
            a.success = true;
            a.message = "OK";
            return id;
        } catch (RuntimeException e) {
            a.message = e.getMessage();
            throw e;
        } finally {
            audit.save(a);
        }
    }
}
