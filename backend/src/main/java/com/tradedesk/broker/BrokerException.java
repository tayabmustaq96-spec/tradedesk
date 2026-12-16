package com.tradedesk.broker;

/** A broker refused or failed a request; the message is safe to show the user. */
public class BrokerException extends RuntimeException {
    public BrokerException(String message) { super(message); }
}
