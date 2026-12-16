package com.tradedesk.broker.angel;

import com.tradedesk.broker.BrokerException;
import com.tradedesk.broker.SessionExpiredException;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.NullNode;

/** Thin HTTP layer over Angel One SmartAPI: adds headers, unwraps {status, message, errorcode, data}. */
@Component
public class AngelClient {

    // Angel's "invalid / expired token" error codes
    private static final Set<String> TOKEN_ERRORS = Set.of("AG8001", "AG8002", "AG8003");

    private final RestClient http;
    private final AngelProperties props;
    private final JsonMapper json;

    public AngelClient(RestClient.Builder builder, AngelProperties props, JsonMapper json) {
        this.props = props;
        this.json = json;
        var timeouts = new SimpleClientHttpRequestFactory();
        // fail fast when Angel is slow or unreachable instead of tying up a request thread
        timeouts.setConnectTimeout(Duration.ofSeconds(5));
        timeouts.setReadTimeout(Duration.ofSeconds(15));
        this.http = builder.requestFactory(timeouts).baseUrl(props.baseUrl()).defaultHeaders(h -> {
            h.setContentType(MediaType.APPLICATION_JSON);
            h.setAccept(List.of(MediaType.APPLICATION_JSON));
            h.set("X-UserType", "USER");
            h.set("X-SourceID", "WEB");
            h.set("X-ClientLocalIP", props.clientLocalIp());
            h.set("X-ClientPublicIP", props.clientPublicIp());
            h.set("X-MACAddress", props.macAddress());
            h.set("X-PrivateKey", props.apiKey());
        }).build();
    }

    /** Returns the "data" field; NullNode when Angel sends none (e.g. an empty order book). */
    public JsonNode post(String path, Object body, String jwt) {
        requireApiKey();
        var req = http.post().uri(path).body(body);
        if (jwt != null) req = req.header("Authorization", "Bearer " + jwt);
        return send(req);
    }

    public JsonNode get(String path, String jwt) {
        requireApiKey();
        return send(http.get().uri(path).header("Authorization", "Bearer " + jwt));
    }

    /** Reads the body as text: Angel sometimes labels JSON as application/octet-stream, or answers in plain text. */
    private JsonNode send(RestClient.RequestHeadersSpec<?> req) {
        try {
            ResponseEntity<String> res = req.retrieve().onStatus(HttpStatusCode::isError, (q, r) -> {})
                    .toEntity(String.class);
            return unwrap(parse(json, res.getStatusCode().value(), res.getBody()));
        } catch (RestClientException e) {
            throw new BrokerException("Angel One is unreachable: " + e.getMessage());
        }
    }

    static JsonNode parse(JsonMapper json, int status, String raw) {
        if (raw == null || raw.isBlank()) throw new BrokerException("Empty reply from Angel One (HTTP " + status + ")");
        try {
            return json.readTree(raw);
        } catch (JacksonException e) {
            String text = raw.strip().replaceAll("\\s+", " ");
            throw new BrokerException("Angel One (HTTP " + status + "): "
                    + (text.length() > 200 ? text.substring(0, 200) + "…" : text));
        }
    }

    static JsonNode unwrap(JsonNode res) {
        if (res == null) throw new BrokerException("Empty reply from Angel One");
        if (!res.path("status").asBoolean(false)) {
            String code = AngelMapper.str(res, "errorcode");
            String msg = AngelMapper.str(res, "message");
            if (TOKEN_ERRORS.contains(code)) throw new SessionExpiredException("Angel session expired, log in again");
            throw new BrokerException("Angel One: " + (msg.isEmpty() ? "request failed" : msg)
                    + (code.isEmpty() ? "" : " (" + code + ")"));
        }
        JsonNode data = res.get("data");
        return data == null ? NullNode.getInstance() : data;
    }

    private void requireApiKey() {
        if (props.apiKey() == null || props.apiKey().isBlank())
            throw new BrokerException("ANGEL_API_KEY is not set in backend/.env");
    }
}
