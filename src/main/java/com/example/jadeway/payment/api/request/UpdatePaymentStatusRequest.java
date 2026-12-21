package com.example.jadeway.payment.api.request;

import com.example.jadeway.payment.domain.PaymentStatus;
import jakarta.validation.constraints.NotNull;

public record UpdatePaymentStatusRequest(@NotNull PaymentStatus status) {}
