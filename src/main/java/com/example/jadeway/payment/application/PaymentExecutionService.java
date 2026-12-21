package com.example.jadeway.payment.application;

import com.example.jadeway.payment.application.command.ExecutePaymentCommand;

public interface PaymentExecutionService {
  void execute(ExecutePaymentCommand command);
}
