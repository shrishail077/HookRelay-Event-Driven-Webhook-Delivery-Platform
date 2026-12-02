package com.hookrelay.repository;

import com.hookrelay.entity.WebhookEvent;
import com.hookrelay.enums.EventType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WebhookEventRepository extends JpaRepository<WebhookEvent, UUID> {

    Optional<WebhookEvent> findByIdempotencyKey(String idempotencyKey);

    Page<WebhookEvent> findByEventType(EventType eventType, Pageable pageable);
}
