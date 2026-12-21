package com.example.jadeway.payment.application.dto;

import com.example.jadeway.payment.domain.PaymentEntity;
import com.example.jadeway.payment.domain.PaymentMethod;
import com.example.jadeway.payment.domain.PaymentStatus;

public record PaymentView(Long id, PaymentStatus status, PaymentMethod method, Long orderId) {
  public static PaymentView from(PaymentEntity payment) {
    return new PaymentView(
        payment.getId(),
        payment.getPaymentStatus(),
        payment.getPaymentMethod(),
        payment.getOrder().getId());
  }
}
