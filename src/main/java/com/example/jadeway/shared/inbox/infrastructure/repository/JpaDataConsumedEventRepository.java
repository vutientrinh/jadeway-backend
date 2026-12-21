package com.example.jadeway.shared.inbox.infrastructure.repository;

import com.example.jadeway.shared.inbox.domain.ConsumedEventEntity;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaDataConsumedEventRepository extends JpaRepository<ConsumedEventEntity, Long> {
  boolean existsByConsumerNameAndEventId(String consumerName, UUID eventId);
}
