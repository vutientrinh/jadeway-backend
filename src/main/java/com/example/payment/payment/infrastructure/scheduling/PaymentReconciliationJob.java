package com.example.payment.payment.infrastructure.scheduling;

import com.example.payment.payment.application.PaymentReconciliationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@ConditionalOnProperty(name = "payment.reconciliation.enabled", havingValue = "true")
public class PaymentReconciliationJob {
  private final PaymentReconciliationService paymentReconciliationService;
  private final int batchSize;

  public PaymentReconciliationJob(
      PaymentReconciliationService paymentReconciliationService,
      @Value("${payment.reconciliation.batch-size:20}") int batchSize) {
    this.paymentReconciliationService = paymentReconciliationService;
    this.batchSize = batchSize;
  }

  @Scheduled(fixedDelayString = "${payment.reconciliation.fixed-delay:10s}")
  public void run() {
    for (Long paymentId : paymentReconciliationService.findDuePaymentIds(batchSize)) {
      try {
        paymentReconciliationService.reconcile(paymentId);
      } catch (RuntimeException e) {
        log.warn("Reconciliation of payment {} failed, will retry: {}", paymentId, e.toString());
      }
    }
  }
}
