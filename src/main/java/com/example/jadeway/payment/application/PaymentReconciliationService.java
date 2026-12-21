package com.example.jadeway.payment.application;

import java.util.List;

public interface PaymentReconciliationService {
  List<Long> findDuePaymentIds(int limit);

  void reconcile(Long paymentId);
}
