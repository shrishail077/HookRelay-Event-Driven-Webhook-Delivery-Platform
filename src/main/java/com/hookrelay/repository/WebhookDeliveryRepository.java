package com.hookrelay.repository;

import com.hookrelay.entity.WebhookDelivery;
import com.hookrelay.enums.DeliveryStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WebhookDeliveryRepository
        extends JpaRepository<WebhookDelivery, UUID>, JpaSpecificationExecutor<WebhookDelivery> {

    Optional<WebhookDelivery> findByEventIdAndEndpointId(UUID eventId, UUID endpointId);

    boolean existsByEventIdAndEndpointId(UUID eventId, UUID endpointId);

    @Query("SELECT d FROM WebhookDelivery d JOIN FETCH d.event JOIN FETCH d.endpoint WHERE d.id = :id")
    Optional<WebhookDelivery> findDetailedById(@Param("id") UUID id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
           UPDATE WebhookDelivery d
              SET d.status = :targetStatus,
                  d.updatedAt = :now
            WHERE d.id = :id
              AND d.status IN :allowedStatuses
              AND (d.status <> com.hookrelay.enums.DeliveryStatus.RETRY_SCHEDULED
                   OR d.nextRetryAt IS NULL
                   OR d.nextRetryAt <= :now)
           """)
    int claimForProcessing(@Param("id") UUID id,
                           @Param("allowedStatuses") Collection<DeliveryStatus> allowedStatuses,
                           @Param("targetStatus") DeliveryStatus targetStatus,
                           @Param("now") Instant now);

    List<WebhookDelivery> findByStatusAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(
            DeliveryStatus status, Instant now, Pageable pageable);
}
