package com.tradedesk.broker;

import java.util.List;

public record Profile(String clientCode, String name, String email, String mobile, String broker,
        List<String> exchanges, List<String> products, String lastLogin) {}
