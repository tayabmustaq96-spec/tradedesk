package com.tradedesk.broker;

public class SessionExpiredException extends RuntimeException {
    public SessionExpiredException(String message) { super(message); }
}
