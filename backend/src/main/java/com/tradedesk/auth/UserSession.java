package com.tradedesk.auth;

import com.tradedesk.broker.Mode;

/** Server-side only: Angel tokens never reach the browser, which holds just the random session id. */
public record UserSession(String id, Mode mode, String clientCode, String name,
        String jwtToken, String refreshToken, String feedToken) {}
