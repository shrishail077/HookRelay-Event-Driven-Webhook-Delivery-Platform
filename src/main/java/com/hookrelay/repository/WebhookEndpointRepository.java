package com.hookrelay.repository;

import com.hookrelay.entity.WebhookEndpoint;
import com.hookrelay.enums.EventType;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WebhookEndpointRepository extends JpaRepository<WebhookEndpoint, UUID> {

    Page<WebhookEndpoint> findByActive(boolean active, Pageable pageable);

    @Query("SELECT DISTINCT e FROM WebhookEndpoint e JOIN e.subscribedEvents ev WHERE e.active = true AND ev = :eventType")
    List<WebhookEndpoint> findActiveBySubscribedEvent(@Param("eventType") EventType eventType);

    @Query("SELECT DISTINCT e FROM WebhookEndpoint e JOIN e.subscribedEvents ev WHERE ev = :eventType")
    Page<WebhookEndpoint> findBySubscribedEvent(@Param("eventType") EventType eventType, Pageable pageable);

    @Query("SELECT DISTINCT e FROM WebhookEndpoint e JOIN e.subscribedEvents ev WHERE ev = :eventType AND e.active = :active")
    Page<WebhookEndpoint> findBySubscribedEventAndActive(@Param("eventType") EventType eventType,
                                                         @Param("active") boolean active,
                                                         Pageable pageable);
}
