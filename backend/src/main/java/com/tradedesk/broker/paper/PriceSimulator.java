package com.tradedesk.broker.paper;

import com.tradedesk.broker.Candle;
import com.tradedesk.broker.Instrument;
import com.tradedesk.broker.Interval;
import com.tradedesk.broker.Quote;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/** Random-walk prices for a fixed set of NSE stocks, so paper mode works with no broker connection. */
@Component
public class PriceSimulator {

    /** Real NSE symbol tokens, so the same watchlist also works in live mode. */
    static final Map<Instrument, BigDecimal> STARTING_PRICES = Map.of(
            new Instrument("NSE", "SBIN-EQ", "3045"), new BigDecimal("812.40"),
            new Instrument("NSE", "RELIANCE-EQ", "2885"), new BigDecimal("1298.75"),
            new Instrument("NSE", "TCS-EQ", "11536"), new BigDecimal("3512.10"),
            new Instrument("NSE", "INFY-EQ", "1594"), new BigDecimal("1604.55"),
            new Instrument("NSE", "HDFCBANK-EQ", "1333"), new BigDecimal("1712.30"),
            new Instrument("NSE", "ICICIBANK-EQ", "4963"), new BigDecimal("1311.05"),
            new Instrument("NSE", "ITC-EQ", "1660"), new BigDecimal("421.85"),
            new Instrument("NSE", "LT-EQ", "11483"), new BigDecimal("3608.20"),
            new Instrument("NSE", "AXISBANK-EQ", "5900"), new BigDecimal("1148.60"),
            new Instrument("NSE", "BHARTIARTL-EQ", "10604"), new BigDecimal("1902.45"));

    private static final BigDecimal TICK = new BigDecimal("0.05");
    private static final double TICK_VOLATILITY = 0.0008;
    private static final int CANDLE_COUNT = 300;

    private final Random random;
    private final Map<String, Instrument> byToken = new ConcurrentHashMap<>();
    private final Map<String, BigDecimal> prevClose = new ConcurrentHashMap<>();
    private final Map<String, BigDecimal> ltp = new ConcurrentHashMap<>();
    private final Map<String, BigDecimal> high = new ConcurrentHashMap<>();
    private final Map<String, BigDecimal> low = new ConcurrentHashMap<>();

    public PriceSimulator() {
        this(new Random());
    }

    PriceSimulator(Random random) {
        this.random = random;
        STARTING_PRICES.forEach((inst, price) -> {
            byToken.put(inst.token(), inst);
            prevClose.put(inst.token(), price);
            setPrice(inst.token(), price);
        });
    }

    public void tick() {
        ltp.forEach((token, p) -> setPrice(token, round(p.doubleValue() * (1 + random.nextGaussian() * TICK_VOLATILITY))));
    }

    /** Also used by tests to move the market. */
    void setPrice(String token, BigDecimal price) {
        ltp.put(token, price);
        high.merge(token, price, BigDecimal::max);
        low.merge(token, price, BigDecimal::min);
    }

    public Optional<Instrument> find(String token) {
        return Optional.ofNullable(byToken.get(token));
    }

    public BigDecimal ltp(String token) {
        return ltp.get(token);
    }

    public BigDecimal prevClose(String token) {
        return prevClose.get(token);
    }

    public Quote quote(Instrument inst) {
        String t = inst.token();
        BigDecimal last = ltp.get(t), close = prevClose.get(t);
        BigDecimal change = last.subtract(close);
        BigDecimal pct = change.multiply(BigDecimal.valueOf(100)).divide(close, 2, RoundingMode.HALF_UP);
        return new Quote(inst.exchange(), t, inst.symbol(), last, close, high.get(t), low.get(t), close, change, pct);
    }

    public List<Instrument> search(String query) {
        String q = query.toUpperCase(Locale.ROOT);
        return byToken.values().stream().filter(i -> i.symbol().contains(q)).sorted(
                (a, b) -> a.symbol().compareTo(b.symbol())).toList();
    }

    /**
     * Candles walked backwards from the current price so the chart's last close equals the live price.
     * shortcut: history is re-derived from the current price on each call, so older candles shift slightly
     * as the price moves; store generated history if a stable chart matters.
     */
    public List<Candle> candles(String token, Interval interval) {
        Random r = new Random(token.hashCode() * 31L + interval.ordinal());
        double vol = 0.0015 * Math.sqrt(interval.seconds / 60.0);
        long now = Instant.now().getEpochSecond();
        long lastStart = now - now % interval.seconds;
        double close = ltp.get(token).doubleValue();
        List<Candle> out = new ArrayList<>(CANDLE_COUNT);
        for (int i = 0; i < CANDLE_COUNT; i++) {
            double open = close / (1 + r.nextGaussian() * vol);
            double hi = Math.max(open, close) * (1 + Math.abs(r.nextGaussian()) * vol / 2);
            double lo = Math.min(open, close) * (1 - Math.abs(r.nextGaussian()) * vol / 2);
            out.add(0, new Candle(lastStart - (long) i * interval.seconds, round(open), round(hi), round(lo),
                    round(close), 1_000 + r.nextInt(50_000)));
            close = open;
        }
        return out;
    }

    /** Round to NSE's 5-paise tick. */
    static BigDecimal round(double price) {
        return BigDecimal.valueOf(price).divide(TICK, 0, RoundingMode.HALF_UP).multiply(TICK).setScale(2);
    }
}
