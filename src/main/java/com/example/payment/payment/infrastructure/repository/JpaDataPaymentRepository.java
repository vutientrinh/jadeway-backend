package com.example.payment.payment.infrastructure.repository;

import com.example.payment.payment.domain.PaymentEntity;
import com.example.payment.payment.domain.PaymentStatus;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface JpaDataPaymentRepository extends JpaRepository<PaymentEntity, Long> {
  @Query("select payment from PaymentEntity payment join fetch payment.order")
  List<PaymentEntity> findAllWithOrder();

  @Query(
      "select payment from PaymentEntity payment join fetch payment.order where payment.id = :id")
  Optional<PaymentEntity> findByIdWithOrder(@Param("id") Long id);

  boolean existsByOrderId(Long orderId);

  @Query(
      """
    select payment.id from PaymentEntity payment
        where (payment.paymentStatus =:reconciliationRequired and payment.updatedAt< :retryBefore)
            or (payment.paymentStatus=:processing and payment.updatedAt< :stuckBefore)
                order by payment.updatedAt
        """)
  List<Long> findIdsDueForReconciliation(
      @Param("retryBefore") LocalDateTime retryBefore,
      @Param("stuckBefore") LocalDateTime stuckBefore,
      @Param("reconciliationRequired") PaymentStatus reconciliationRequired,
      @Param("processing") PaymentStatus processing,
      Pageable pageable);
}
