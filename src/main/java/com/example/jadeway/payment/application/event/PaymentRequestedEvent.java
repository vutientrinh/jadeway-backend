package com.example.jadeway.payment.application.event;

import com.example.jadeway.payment.domain.PaymentMethod;
import java.math.BigDecimal;

public record PaymentRequestedEvent(
    Long paymentId, Long orderId, BigDecimal amount, PaymentMethod paymentMethod) {}
