package com.example.jadeway.payment.api.request;

import com.example.jadeway.payment.domain.PaymentMethod;
import jakarta.validation.constraints.NotNull;

public record CreatePaymentRequest(@NotNull Long orderId, @NotNull PaymentMethod method) {}
