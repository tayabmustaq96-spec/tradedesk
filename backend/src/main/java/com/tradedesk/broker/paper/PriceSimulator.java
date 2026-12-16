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
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Random-walk prices so paper mode works with no broker connection. A stock starts ticking the first
 * time anyone looks at it. The ten below start near real prices; any other stock gets a made-up but
 * stable starting price (there is no real price without a broker login).
 */
@Component
public class PriceSimulator {

    /** Real NSE symbol tokens, so the default watchlist also works in live mode. */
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
    private final Map<String, Instrument> tracked = new ConcurrentHashMap<>();
    private final Map<String, BigDecimal> prevClose = new ConcurrentHashMap<>();
    private final Map<String, BigDecimal> ltp = new ConcurrentHashMap<>();
    private final Map<String, BigDecimal> high = new ConcurrentHashMap<>();
    private final Map<String, BigDecimal> low = new ConcurrentHashMap<>();

    public PriceSimulator() {
        this(new Random());
    }

    PriceSimulator(Random random) {
        this.random = random;
        STARTING_PRICES.keySet().forEach(this::track);
    }

    static String key(Instrument i) {
        return i.exchange() + ":" + i.token();
    }

    /** Starts simulating the stock if it is new; returns the instrument as first registered. */
    public Instrument track(Instrument i) {
        String k = key(i);
        Instrument known = tracked.putIfAbsent(k, i);
        if (known != null) return known;
        BigDecimal start = STARTING_PRICES.getOrDefault(i, startingPrice(k));
        prevClose.put(k, start);
        setPrice(i, start);
        return i;
    }

    /** Stable per stock so a restart shows the same price: between ₹50 and ₹3,000. */
    static BigDecimal startingPrice(String key) {
        return round(50 + new Random(key.hashCode()).nextDouble() * 2950);
    }

    public void tick() {
        tracked.values().forEach(i -> setPrice(i, round(ltp(i).doubleValue() * (1 + random.nextGaussian() * TICK_VOLATILITY))));
    }

    /** Also used by tests to move the market. */
    void setPrice(Instrument i, BigDecimal price) {
        String k = key(i);
        ltp.put(k, price);
        high.merge(k, price, BigDecimal::max);
        low.merge(k, price, BigDecimal::min);
    }

    public BigDecimal ltp(Instrument i) {
        return ltp.get(key(i));
    }

    public BigDecimal prevClose(Instrument i) {
        return prevClose.get(key(i));
    }

    public Quote quote(Instrument i) {
        String k = key(i);
        BigDecimal last = ltp.get(k), close = prevClose.get(k);
        BigDecimal change = last.subtract(close);
        BigDecimal pct = change.multiply(BigDecimal.valueOf(100)).divide(close, 2, RoundingMode.HALF_UP);
        return new Quote(i.exchange(), i.token(), i.symbol(), last, close, high.get(k), low.get(k), close, change, pct);
    }

    /**
     * Candles walked backwards from the current price so the chart's last close equals the live price.
     * shortcut: history is re-derived from the current price on each call, so older candles shift slightly
     * as the price moves; store generated history if a stable chart matters.
     */
    public List<Candle> candles(Instrument inst, Interval interval) {
        Random r = new Random(key(inst).hashCode() * 31L + interval.ordinal());
        double vol = Math.min(0.02, 0.001 * Math.sqrt(interval.seconds / 60.0)); // at most ~2% per candle
        long now = Instant.now().getEpochSecond();
        long lastStart = now - now % interval.seconds;
        double close = ltp(inst).doubleValue();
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
