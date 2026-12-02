package com.hookrelay.repository;

import com.hookrelay.entity.DeliveryAttempt;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryAttemptRepository extends JpaRepository<DeliveryAttempt, UUID> {

    List<DeliveryAttempt> findByDeliveryIdOrderByAttemptNumberAsc(UUID deliveryId);

    Page<DeliveryAttempt> findByDeliveryIdOrderByAttemptNumberAsc(UUID deliveryId, Pageable pageable);
}
