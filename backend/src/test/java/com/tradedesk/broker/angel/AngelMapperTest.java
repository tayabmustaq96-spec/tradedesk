package com.tradedesk.broker.angel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tradedesk.broker.BrokerException;
import com.tradedesk.broker.SessionExpiredException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class AngelMapperTest {

    final JsonMapper json = JsonMapper.builder().build();

    JsonNode parse(String s) {
        return json.readTree(s);
    }

    @Test
    void holdingAcceptsNumbersAsStringsAndAddsUnsettledQuantity() {
        var h = AngelMapper.holding(parse("""
                {"tradingsymbol":"SBIN-EQ","exchange":"NSE","symboltoken":"3045","isin":"INE062A01020",
                 "quantity":"8","t1quantity":2,"averageprice":"750.5","ltp":812.4,"close":"805",
                 "profitandloss":"619","pnlpercentage":8.25}"""));
        assertThat(h.quantity()).isEqualTo(10);
        assertThat(h.avgPrice()).isEqualByComparingTo("750.5");
        assertThat(h.ltp()).isEqualByComparingTo("812.4");
        assertThat(h.pnl()).isEqualByComparingTo("619");
    }

    @Test
    void missingOrNullFieldsBecomeZeroOrEmpty() {
        var o = AngelMapper.order(parse("""
                {"orderid":"241216000123","tradingsymbol":"SBIN-EQ","price":null,"orderstatus":"open"}"""));
        assertThat(o.price()).isZero();
        assertThat(o.message()).isEmpty();
        assertThat(o.status()).isEqualTo("open");
    }

    @Test
    void candleRowParsesIstTimestamp() {
        var c = AngelMapper.candle(parse("[\"2024-01-05T09:15:00+05:30\", 640.1, 645, 638.25, 644.9, 1250000]"));
        assertThat(c.time()).isEqualTo(1704426300L);
        assertThat(c.close()).isEqualByComparingTo("644.9");
        assertThat(c.volume()).isEqualTo(1250000);
    }

    @Test
    void unwrapReturnsDataOrThrowsBrokerErrors() {
        assertThat(AngelClient.unwrap(parse("{\"status\":true,\"data\":{\"orderid\":\"1\"}}")).path("orderid").asString())
                .isEqualTo("1");
        assertThat(AngelClient.unwrap(parse("{\"status\":true,\"data\":null}")).isNull()).isTrue();
        assertThatThrownBy(() -> AngelClient.unwrap(parse("{\"status\":false,\"message\":\"Invalid totp\",\"errorcode\":\"AB1050\"}")))
                .isInstanceOf(BrokerException.class).hasMessage("Angel One: Invalid totp (AB1050)");
        assertThatThrownBy(() -> AngelClient.unwrap(parse("{\"status\":false,\"message\":\"Invalid Token\",\"errorcode\":\"AG8001\"}")))
                .isInstanceOf(SessionExpiredException.class);
    }

    @Test
    void parseAcceptsJsonWhateverTheLabelAndShowsPlainTextErrors() {
        assertThat(AngelClient.parse(json, 200, "{\"status\":true,\"data\":[]}").path("status").asBoolean()).isTrue();
        assertThatThrownBy(() -> AngelClient.parse(json, 403, "Access denied because of exceeding access rate"))
                .isInstanceOf(BrokerException.class)
                .hasMessage("Angel One (HTTP 403): Access denied because of exceeding access rate");
        assertThatThrownBy(() -> AngelClient.parse(json, 502, "")).hasMessageContaining("Empty reply");
    }
}
