package com.tradedesk.broker.angel;

import com.tradedesk.broker.Candle;
import com.tradedesk.broker.Funds;
import com.tradedesk.broker.Holding;
import com.tradedesk.broker.Instrument;
import com.tradedesk.broker.Order;
import com.tradedesk.broker.Position;
import com.tradedesk.broker.Profile;
import com.tradedesk.broker.Quote;
import com.tradedesk.broker.Trade;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import tools.jackson.databind.JsonNode;

/** Angel JSON -> app types. Angel sends numbers as strings or numbers, and missing fields as null. */
final class AngelMapper {

    private AngelMapper() {}

    static String str(JsonNode n, String field) {
        JsonNode v = n.path(field);
        return v.isNull() || !v.isValueNode() ? "" : v.asString();
    }

    static BigDecimal dec(JsonNode n, String field) {
        JsonNode v = n.path(field);
        if (v.isNumber()) return v.decimalValue();
        String s = str(n, field).trim();
        try {
            return s.isEmpty() ? BigDecimal.ZERO : new BigDecimal(s);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    static long lng(JsonNode n, String field) {
        return dec(n, field).longValue();
    }

    static <T> List<T> list(JsonNode arr, Function<JsonNode, T> f) {
        List<T> out = new ArrayList<>();
        if (arr != null && arr.isArray()) arr.forEach(n -> out.add(f.apply(n)));
        return out;
    }

    private static List<String> strings(JsonNode arr) {
        return list(arr, JsonNode::asString);
    }

    static Profile profile(JsonNode d) {
        return new Profile(str(d, "clientcode"), str(d, "name"), str(d, "email"), str(d, "mobileno"),
                str(d, "brokerid"), strings(d.path("exchanges")), strings(d.path("products")), str(d, "lastlogintime"));
    }

    static Funds funds(JsonNode d) {
        return new Funds(dec(d, "availablecash"), dec(d, "net"), dec(d, "utiliseddebits"), dec(d, "collateral"),
                dec(d, "m2mrealized"), dec(d, "m2munrealized"));
    }

    static Holding holding(JsonNode d) {
        // t1quantity = bought but not yet settled; the user still owns it
        return new Holding(str(d, "tradingsymbol"), str(d, "exchange"), str(d, "symboltoken"), str(d, "isin"),
                lng(d, "quantity") + lng(d, "t1quantity"), dec(d, "averageprice"), dec(d, "ltp"), dec(d, "close"),
                dec(d, "profitandloss"), dec(d, "pnlpercentage"));
    }

    static Position position(JsonNode d) {
        return new Position(str(d, "tradingsymbol"), str(d, "exchange"), str(d, "symboltoken"), str(d, "producttype"),
                lng(d, "netqty"), lng(d, "buyqty"), lng(d, "sellqty"), dec(d, "buyavgprice"), dec(d, "sellavgprice"),
                dec(d, "ltp"), dec(d, "realised"), dec(d, "unrealised"), dec(d, "pnl"));
    }

    static Order order(JsonNode d) {
        return new Order(str(d, "orderid"), str(d, "tradingsymbol"), str(d, "exchange"), str(d, "symboltoken"),
                str(d, "transactiontype"), str(d, "ordertype"), str(d, "producttype"), str(d, "variety"),
                lng(d, "quantity"), lng(d, "filledshares"), dec(d, "price"), dec(d, "triggerprice"),
                dec(d, "averageprice"), str(d, "orderstatus"), str(d, "text"), str(d, "updatetime"));
    }

    static Trade trade(JsonNode d) {
        return new Trade(str(d, "orderid"), str(d, "fillid"), str(d, "tradingsymbol"), str(d, "exchange"),
                str(d, "transactiontype"), str(d, "producttype"), lng(d, "fillsize"), dec(d, "fillprice"),
                str(d, "filltime"));
    }

    static Quote quote(JsonNode d) {
        return new Quote(str(d, "exchange"), str(d, "symbolToken"), str(d, "tradingSymbol"), dec(d, "ltp"),
                dec(d, "open"), dec(d, "high"), dec(d, "low"), dec(d, "close"), dec(d, "netChange"),
                dec(d, "percentChange"));
    }

    /** Angel candle row: [ "2024-01-05T09:15:00+05:30", open, high, low, close, volume ]. */
    static Candle candle(JsonNode row) {
        long t = OffsetDateTime.parse(row.get(0).asString()).toEpochSecond();
        return new Candle(t, num(row.get(1)), num(row.get(2)), num(row.get(3)), num(row.get(4)), num(row.get(5)).longValue());
    }

    private static BigDecimal num(JsonNode v) {
        return v.isNumber() ? v.decimalValue() : new BigDecimal(v.asString().trim());
    }

    static Instrument instrument(JsonNode d) {
        return new Instrument(str(d, "exchange"), str(d, "tradingsymbol"), str(d, "symboltoken"));
    }
}
