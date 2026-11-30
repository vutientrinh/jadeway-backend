package com.example.payment.payment.infrastructure.repository;

import com.example.payment.payment.application.PaymentRepository;
import com.example.payment.payment.domain.PaymentEntity;
import com.example.payment.payment.domain.PaymentStatus;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class JpaPaymentRepository implements PaymentRepository {
  private final JpaDataPaymentRepository jpaDataPaymentRepository;

  @Override
  public Optional<PaymentEntity> findById(Long id) {
    return jpaDataPaymentRepository.findByIdWithOrder(id);
  }

  @Override
  public List<PaymentEntity> findAll() {
    return jpaDataPaymentRepository.findAllWithOrder();
  }

  @Override
  public PaymentEntity save(PaymentEntity paymentEntity) {
    return jpaDataPaymentRepository.save(paymentEntity);
  }

  @Override
  public boolean existsByOrderId(Long orderId) {
    return jpaDataPaymentRepository.existsByOrderId(orderId);
  }

  @Override
  public List<Long> findIdsDueForReconciliation(
      LocalDateTime retryBefore, LocalDateTime stuckBefore, int limit) {
    return jpaDataPaymentRepository.findIdsDueForReconciliation(
        retryBefore,
        stuckBefore,
        PaymentStatus.RECONCILIATION_REQUIRED,
        PaymentStatus.PROCESSING,
        PageRequest.of(0, limit));
  }
}
