package com.tradedesk.audit;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderAuditRepository extends JpaRepository<OrderAudit, Long> {

    List<OrderAudit> findTop50ByClientCodeAndModeOrderByCreatedAtDesc(String clientCode, String mode);
}
