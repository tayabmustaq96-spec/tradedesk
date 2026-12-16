package com.tradedesk.auth;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/** Resolves the session cookie for every /api call except login; 401 when missing or expired. */
@Component
public class SessionInterceptor implements HandlerInterceptor {

    public static final String COOKIE = "TD_SESSION";
    public static final String ATTR = "session";

    private final SessionStore store;

    public SessionInterceptor(SessionStore store) {
        this.store = store;
    }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) throws Exception {
        var session = Arrays.stream(req.getCookies() == null ? new Cookie[0] : req.getCookies())
                .filter(c -> COOKIE.equals(c.getName())).findFirst().flatMap(c -> store.find(c.getValue()));
        if (session.isEmpty()) {
            res.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            res.setContentType("application/json");
            res.getWriter().write("{\"error\":\"Not logged in\"}");
            return false;
        }
        req.setAttribute(ATTR, session.get());
        return true;
    }
}
