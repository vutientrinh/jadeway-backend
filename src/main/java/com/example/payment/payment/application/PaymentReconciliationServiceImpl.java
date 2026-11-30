package com.example.payment.payment.application;

import com.example.payment.payment.domain.PaymentEntity;
import com.example.payment.payment.domain.PaymentStatus;
import com.example.payment.shared.application.ResourceNotFoundException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
public class PaymentReconciliationServiceImpl implements PaymentReconciliationService {

  static final String NOT_FOUND_AT_PROVIDER = "Provider has no record of this charge";

  private final PaymentRepository paymentRepository;
  private final PaymentProvider paymentProvider;
  private final PaymentStatusChangedOutbox paymentStatusChangedOutbox;
  private final TransactionTemplate transactionTemplate;
  private final Duration retryAfter;
  private final Duration stuckAfter;

  public PaymentReconciliationServiceImpl(
      PaymentRepository paymentRepository,
      PaymentProvider paymentProvider,
      PaymentStatusChangedOutbox paymentStatusChangedOutbox,
      TransactionTemplate transactionTemplate,
      @Value("${payment.reconciliation.retry-after:30s}") Duration retryAfter,
      @Value("${payment.reconciliation.stuck-after:5m}") Duration stuckAfter) {
    this.paymentRepository = paymentRepository;
    this.paymentProvider = paymentProvider;
    this.paymentStatusChangedOutbox = paymentStatusChangedOutbox;
    this.transactionTemplate = transactionTemplate;
    this.retryAfter = retryAfter;
    this.stuckAfter = stuckAfter;
  }

  @Override
  public List<Long> findDuePaymentIds(int limit) {
    LocalDateTime now = LocalDateTime.now();
    return paymentRepository.findIdsDueForReconciliation(
        now.minus(retryAfter), now.minus(stuckAfter), limit);
  }

  @Override
  public void reconcile(Long paymentId) {
    Boolean due = transactionTemplate.execute(status -> markForReconciliation(paymentId));
    if (!Boolean.TRUE.equals(due)) {
      return;
    }
    Optional<PaymentProviderResult> found =
        paymentProvider.findByIdempotencyKey(PaymentExecutionServiceImpl.idempotencyKey(paymentId));
    transactionTemplate.executeWithoutResult(status -> resolve(paymentId, found));
  }

  private void resolve(Long paymentId, Optional<PaymentProviderResult> found) {
    PaymentEntity payment = loadPayment(paymentId);
    if (payment.getPaymentStatus() != PaymentStatus.RECONCILIATION_REQUIRED) return;
    if (found.isEmpty()) {
      payment.fail(null, NOT_FOUND_AT_PROVIDER);
    } else {
      PaymentProviderResult paymentProviderResult = found.get();
      switch (paymentProviderResult.outcome()) {
        case SUCCEEDED -> payment.complete(paymentProviderResult.providerReference());
        case DECLINED ->
            payment.fail(
                paymentProviderResult.providerReference(), paymentProviderResult.failureReason());
      }
    }
    paymentStatusChangedOutbox.append(payment, PaymentStatus.RECONCILIATION_REQUIRED);
    log.info("Payment {} reconciled -> {}", paymentId, payment.getPaymentStatus());
  }

  private boolean markForReconciliation(Long paymentId) {
    PaymentEntity payment = loadPayment(paymentId);
    switch (payment.getPaymentStatus()) {
      case PROCESSING -> {
        payment.requireReconciliation("Stuck in PROCESSING");
        paymentStatusChangedOutbox.append(payment, PaymentStatus.PROCESSING);
        log.warn("Payment {} stuck in PROCESSING -> RECONCILIATION_REQUIRED", paymentId);
        return true;
      }
      case RECONCILIATION_REQUIRED -> {
        return true;
      }
      default -> {
        return false;
      }
    }
  }

  private PaymentEntity loadPayment(Long paymentId) {
    return paymentRepository
        .findById(paymentId)
        .orElseThrow(() -> new ResourceNotFoundException("Payment", paymentId));
  }
}
