package com.tradedesk.broker;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class InstrumentCatalogTest {

    static final String MASTER = """
            [
             {"token":"99926000","symbol":"Nifty 50","name":"NIFTY","instrumenttype":"AMXIDX","exch_seg":"NSE","lotsize":"1"},
             {"token":"3045","symbol":"SBIN-EQ","name":"SBIN","instrumenttype":"","exch_seg":"NSE","lotsize":"1"},
             {"token":"500112","symbol":"SBIN","name":"SBIN","instrumenttype":"","exch_seg":"BSE"},
             {"token":"11536","symbol":"TCS-EQ","name":"TCS","instrumenttype":"","exch_seg":"NSE"},
             {"token":"7777","symbol":"SBINGOLD-GS","name":"SBINGOLD","instrumenttype":"","exch_seg":"NSE"},
             {"token":"8888","symbol":"SBINOPT","name":"SBIN","instrumenttype":"OPTSTK","exch_seg":"NFO"},
             {"token":"958972","symbol":"75IRFC29","name":"IRFC","instrumenttype":"","exch_seg":"BSE"},
             {"token":"9999","symbol":"PSBINFRA-EQ","name":"PSBINFRA","instrumenttype":"","exch_seg":"NSE"}
            ]""";

    InstrumentCatalog catalog;

    @BeforeEach
    void setUp() {
        catalog = new InstrumentCatalog(JsonMapper.builder().build(), "unused", "");
        catalog.load(new ByteArrayInputStream(MASTER.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void keepsOnlyCashStocksAndSkipsIndicesDerivativesAndBonds() {
        assertThat(catalog.find("NSE", "3045")).isPresent();
        assertThat(catalog.find("BSE", "500112")).isPresent();
        assertThat(catalog.find("NSE", "99926000")).isEmpty();
        assertThat(catalog.find("NFO", "8888")).isEmpty();
        assertThat(catalog.find("NSE", "7777")).isEmpty();
        assertThat(catalog.find("BSE", "958972")).isEmpty();
    }

    @Test
    void exactMatchComesFirstWithNseBeforeBse() {
        assertThat(catalog.search("sbin")).extracting(Instrument::symbol)
                .containsExactly("SBIN-EQ", "SBIN", "PSBINFRA-EQ");
        assertThat(catalog.search("  ")).isEmpty();
    }

    @Test
    void loadsFallbackFileWhenGiven(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        var file = dir.resolve("scrip.json");
        java.nio.file.Files.writeString(file, MASTER);
        var fromFile = new InstrumentCatalog(JsonMapper.builder().build(), "unused", file.toString());
        fromFile.loadFallbackFile();
        assertThat(fromFile.find("NSE", "3045")).isPresent();

        var missing = new InstrumentCatalog(JsonMapper.builder().build(), "unused", dir.resolve("nope.json").toString());
        missing.loadFallbackFile();
        assertThat(missing.isLoaded()).isFalse();
    }
}
