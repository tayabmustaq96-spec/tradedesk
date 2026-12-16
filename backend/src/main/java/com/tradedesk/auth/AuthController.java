package com.tradedesk.auth;

import com.tradedesk.AppProperties;
import com.tradedesk.broker.BrokerException;
import com.tradedesk.broker.Mode;
import com.tradedesk.broker.angel.AngelBroker;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    /** PIN and TOTP are passed straight to Angel and never stored or logged. */
    public record LoginRequest(@NotNull Mode mode, String clientCode, String pin, String totp) {}

    private final AngelBroker angel;
    private final SessionStore store;
    private final AppProperties props;

    public AuthController(AngelBroker angel, SessionStore store, AppProperties props) {
        this.angel = angel;
        this.store = store;
        this.props = props;
    }

    @PostMapping("/login")
    public Map<String, Object> login(@Valid @RequestBody LoginRequest r, HttpServletResponse res) {
        String id = UUID.randomUUID().toString();
        UserSession session;
        if (r.mode() == Mode.PAPER) {
            String code = r.clientCode() == null || r.clientCode().isBlank() ? "DEMO" : r.clientCode().trim();
            if (!code.matches("[A-Za-z0-9]{1,20}")) throw new IllegalArgumentException("Client code must be letters and digits");
            session = new UserSession(id, Mode.PAPER, code.toUpperCase(), "Paper Trader", null, null, null);
        } else {
            if (r.clientCode() == null || !r.clientCode().trim().matches("[A-Za-z0-9]{1,20}"))
                throw new IllegalArgumentException("Enter your Angel One client code");
            if (r.pin() == null || !r.pin().matches("\\d{4,6}")) throw new IllegalArgumentException("PIN must be 4 to 6 digits");
            if (r.totp() == null || !r.totp().matches("\\d{6}")) throw new IllegalArgumentException("TOTP must be 6 digits");
            String code = r.clientCode().trim().toUpperCase();
            if (!props.mayLogInLive(code)) {
                log.warn("live login refused for client code not in ALLOWED_CLIENT_CODES");
                throw new BrokerException("Live login is not enabled for this client code on this server. Try paper trading.");
            }
            JsonNode t = angel.login(code, r.pin(), r.totp());
            String jwt = t.path("jwtToken").asString("");
            if (jwt.isEmpty()) throw new BrokerException("Angel One login returned no token");
            session = new UserSession(id, Mode.LIVE, code, code, jwt, t.path("refreshToken").asString(""),
                    t.path("feedToken").asString(""));
            session = new UserSession(id, Mode.LIVE, code, angel.profile(session).name(), jwt,
                    session.refreshToken(), session.feedToken());
        }
        store.save(session);
        res.addHeader(HttpHeaders.SET_COOKIE, cookie(id, SessionStore.TTL).toString());
        log.info("login clientCode={} mode={}", session.clientCode(), session.mode());
        return me(session);
    }

    @PostMapping("/logout")
    public void logout(@RequestAttribute(SessionInterceptor.ATTR) UserSession s, HttpServletResponse res) {
        if (s.mode() == Mode.LIVE) {
            try {
                angel.logout(s);
            } catch (RuntimeException e) {
                log.warn("Angel logout failed, clearing local session anyway: {}", e.getMessage());
            }
        }
        store.delete(s.id());
        res.addHeader(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString());
    }

    @GetMapping("/me")
    public Map<String, Object> me(@RequestAttribute(SessionInterceptor.ATTR) UserSession s) {
        return Map.of("clientCode", s.clientCode(), "name", s.name(), "mode", s.mode(),
                "liveOrdersEnabled", props.liveOrdersEnabled());
    }

    private ResponseCookie cookie(String value, Duration maxAge) {
        // SameSite=Strict blocks cross-site requests from carrying the cookie (CSRF)
        return ResponseCookie.from(SessionInterceptor.COOKIE, value).httpOnly(true).secure(props.cookieSecure())
                .sameSite("Strict").path("/").maxAge(maxAge).build();
    }
}
