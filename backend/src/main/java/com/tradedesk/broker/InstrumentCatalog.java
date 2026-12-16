package com.tradedesk.broker;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.MappingIterator;
import tools.jackson.databind.json.JsonMapper;

/**
 * Every NSE/BSE stock, from Angel One's public scrip master (no login needed).
 * Downloaded in the background at startup and every morning; search uses it in both modes.
 */
@Component
public class InstrumentCatalog {

    private static final Logger log = LoggerFactory.getLogger(InstrumentCatalog.class);
    // NSE equity series that trade like normal shares: regular, trade-for-trade, SME
    private static final Set<String> NSE_SERIES = Set.of("EQ", "BE", "SM", "ST");
    private static final int MAX_RESULTS = 25;

    /** One row of the scrip master; unknown fields are ignored. */
    record Row(String token, String symbol, String name, String instrumenttype, String exch_seg) {}

    private record Entry(Instrument instrument, String name) {}

    private final JsonMapper json;
    private final String url;
    private final String fallbackFile;
    private volatile List<Entry> entries = List.of();
    private volatile Map<String, Instrument> byKey = Map.of();

    public InstrumentCatalog(JsonMapper json, @Value("${angel.scrip-master-url}") String url,
            @Value("${angel.scrip-master-file:}") String fallbackFile) {
        this.json = json;
        this.url = url;
        this.fallbackFile = fallbackFile;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void loadInBackground() {
        Thread.ofVirtual().name("scrip-master").start(this::refresh);
    }

    // Angel republishes the file before the market opens
    @Scheduled(cron = "0 30 8 * * MON-FRI", zone = "Asia/Kolkata")
    public void refresh() {
        try {
            HttpResponse<InputStream> res = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NORMAL).build()
                    .send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(2)).build(),
                            HttpResponse.BodyHandlers.ofInputStream());
            if (res.statusCode() != 200) throw new IOException("HTTP " + res.statusCode());
            try (InputStream in = res.body()) {
                load(in);
            }
            log.info("Loaded {} NSE/BSE stocks from Angel One scrip master", entries.size());
        } catch (IOException | RuntimeException e) {
            log.warn("Could not download the stock list ({})", e.getMessage());
            loadFallbackFile();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** For servers Angel One blocks: a copy of the scrip master uploaded from a machine that can reach it. */
    void loadFallbackFile() {
        if (fallbackFile == null || fallbackFile.isBlank()) {
            log.warn("No SCRIP_MASTER_FILE set; search falls back to a smaller list");
            return;
        }
        try (InputStream in = java.nio.file.Files.newInputStream(java.nio.file.Path.of(fallbackFile))) {
            load(in);
            log.info("Loaded {} NSE/BSE stocks from {}", entries.size(), fallbackFile);
        } catch (IOException | RuntimeException e) {
            log.warn("Could not read {} ({}); search falls back to a smaller list", fallbackFile, e.getMessage());
        }
    }

    /** Streams the JSON array so the 40 MB file never sits in memory as a tree. */
    void load(InputStream in) {
        List<Entry> list = new ArrayList<>();
        Map<String, Instrument> keys = new HashMap<>();
        try (MappingIterator<Row> rows = json.readerFor(Row.class)
                .without(tools.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES).readValues(in)) {
            while (rows.hasNext()) {
                Row r = rows.next();
                if (!isStock(r)) continue;
                Instrument i = new Instrument(r.exch_seg(), r.symbol(), r.token());
                list.add(new Entry(i, r.name() == null ? "" : r.name().toUpperCase(Locale.ROOT)));
                keys.put(key(i.exchange(), i.token()), i);
            }
        }
        list.sort(Comparator.comparing(e -> e.instrument().symbol()));
        entries = List.copyOf(list);
        byKey = Map.copyOf(keys);
    }

    static boolean isStock(Row r) {
        if (r.token() == null || r.symbol() == null || !"".equals(r.instrumenttype())) return false;
        // BSE lists bonds as plain rows too; their symbols start with the coupon, e.g. 75IRFC29
        if ("BSE".equals(r.exch_seg())) return !Character.isDigit(r.symbol().charAt(0));
        if (!"NSE".equals(r.exch_seg())) return false;
        int dash = r.symbol().lastIndexOf('-');
        return dash > 0 && NSE_SERIES.contains(r.symbol().substring(dash + 1));
    }

    public boolean isLoaded() {
        return !entries.isEmpty();
    }

    public Optional<Instrument> find(String exchange, String token) {
        return Optional.ofNullable(byKey.get(key(exchange, token)));
    }

    /** Exact symbol first, then symbols starting with the query, then names containing it. NSE before BSE. */
    public List<Instrument> search(String query) {
        String q = query.trim().toUpperCase(Locale.ROOT);
        if (q.isEmpty()) return List.of();
        return entries.stream().filter(e -> e.instrument().symbol().contains(q) || e.name().contains(q))
                .sorted(Comparator.comparingInt((Entry e) -> rank(e, q))
                        .thenComparing(e -> !"NSE".equals(e.instrument().exchange()))
                        .thenComparingInt(e -> e.instrument().symbol().length()))
                .limit(MAX_RESULTS).map(Entry::instrument).toList();
    }

    private static int rank(Entry e, String q) {
        String base = e.instrument().symbol().replaceFirst("-[A-Z]{2}$", "");
        if (base.equals(q) || e.name().equals(q)) return 0;
        if (base.startsWith(q)) return 1;
        if (e.name().startsWith(q)) return 2;
        return 3;
    }

    private static String key(String exchange, String token) {
        return exchange + ":" + token;
    }
}
