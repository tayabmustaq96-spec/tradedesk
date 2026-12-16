package com.tradedesk.audit;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

/** Every order action sent through the app, successful or not: who, what, when, and the broker's answer. */
@Entity
@Table(name = "order_audit", indexes = @Index(columnList = "clientCode, createdAt"))
public class OrderAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;
    public String clientCode;
    public String mode;
    public String action;
    public String orderId;
    public String symbol;
    public String side;
    public String orderType;
    public Long quantity;
    public BigDecimal price;
    public boolean success;
    public String message;
    public Instant createdAt = Instant.now();
}
