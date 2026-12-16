package com.tradedesk.broker.angel;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** Angel requires the client IPs and MAC address as headers on every call. */
@ConfigurationProperties("angel")
public record AngelProperties(String baseUrl, String apiKey, String clientLocalIp, String clientPublicIp,
        String macAddress) {}
