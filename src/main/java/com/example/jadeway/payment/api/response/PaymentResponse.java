package com.example.jadeway.payment.api.response;

import com.example.jadeway.payment.domain.PaymentMethod;
import com.example.jadeway.payment.domain.PaymentStatus;

public record PaymentResponse(Long id, PaymentStatus status, PaymentMethod method, Long orderId) {}
