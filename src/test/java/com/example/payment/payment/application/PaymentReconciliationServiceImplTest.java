package com.example.payment.payment.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import com.example.payment.order.domain.OrderEntity;
import com.example.payment.order.domain.OrderStatus;
import com.example.payment.payment.domain.PaymentEntity;
import com.example.payment.payment.domain.PaymentMethod;
import com.example.payment.payment.domain.PaymentStatus;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@ExtendWith(MockitoExtension.class)
class PaymentReconciliationServiceImplTest {
  @Mock private PaymentRepository paymentRepository;
  @Mock private PaymentProvider paymentProvider;
  @Mock private PaymentStatusChangedOutbox paymentStatusChangedOutbox;
  @Mock private PlatformTransactionManager transactionManager;

  private PaymentReconciliationServiceImpl paymentReconciliationService;

  @BeforeEach
  void setUp() {
    paymentReconciliationService =
        new PaymentReconciliationServiceImpl(
            paymentRepository,
            paymentProvider,
            paymentStatusChangedOutbox,
            new TransactionTemplate(transactionManager),
            Duration.ofSeconds(30),
            Duration.ofMinutes(5));
  }

  @Test
  void providerSaySucceededCompletesPayment() {
    PaymentEntity payment = payment(PaymentStatus.RECONCILIATION_REQUIRED);
    when(paymentRepository.findById(99L)).thenReturn(Optional.of(payment));
    when(paymentProvider.findByIdempotencyKey("payment-99"))
        .thenReturn(Optional.of(PaymentProviderResult.succeeded("STUB-1")));
    paymentReconciliationService.reconcile(99L);
    assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.COMPLETED);
    assertThat(payment.getOrder().getOrderStatus()).isEqualTo(OrderStatus.PAID);
    assertThat(payment.getProviderReference()).isEqualTo("STUB-1");
    assertThat(payment.getFailureReason()).isNull();

    verify(paymentStatusChangedOutbox).append(payment, PaymentStatus.RECONCILIATION_REQUIRED);
    verify(paymentProvider, never()).charge(any(), any(), any(), any());
  }

  @Test
  void providerHasNoRecordFailsPayment() {
    PaymentEntity payment = payment(PaymentStatus.RECONCILIATION_REQUIRED);
    when(paymentRepository.findById(99L)).thenReturn(Optional.of(payment));
    when(paymentProvider.findByIdempotencyKey("payment-99")).thenReturn(Optional.empty());
    paymentReconciliationService.reconcile(99L);
    assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.FAILED);
    assertThat(payment.getOrder().getOrderStatus()).isEqualTo(OrderStatus.PAYMENT_FAILED);
    assertThat(payment.getFailureReason())
        .isEqualTo(PaymentReconciliationServiceImpl.NOT_FOUND_AT_PROVIDER);
  }

  @Test
  void stuckProcessingPaymentIsMarksThenResolved() {
    PaymentEntity payment = payment(PaymentStatus.PROCESSING);
    when(paymentRepository.findById(99L)).thenReturn(Optional.of(payment));
    when(paymentProvider.findByIdempotencyKey("payment-99"))
        .thenReturn(Optional.of(PaymentProviderResult.succeeded("STUB-1")));
    paymentReconciliationService.reconcile(99L);
    assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.COMPLETED);
    verify(paymentStatusChangedOutbox).append(payment, PaymentStatus.PROCESSING);
    verify(paymentStatusChangedOutbox).append(payment, PaymentStatus.RECONCILIATION_REQUIRED);
  }

  @Test
  void providerLookupErrorLeavesPaymentForNextRun() {
    PaymentEntity payment = payment(PaymentStatus.RECONCILIATION_REQUIRED);
    when(paymentRepository.findById(99L)).thenReturn(Optional.of(payment));
    when(paymentProvider.findByIdempotencyKey("payment-99"))
        .thenThrow(new IllegalStateException("Provider down"));

    assertThatThrownBy(() -> paymentReconciliationService.reconcile(99L))
        .isInstanceOf(IllegalStateException.class);
    assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.RECONCILIATION_REQUIRED);
    verifyNoInteractions(paymentStatusChangedOutbox);
  }

  @Test
  void alreadyResolvedPaymentIsLeftAlone() {
    when(paymentRepository.findById(99L)).thenReturn(Optional.of(payment(PaymentStatus.COMPLETED)));
    paymentReconciliationService.reconcile(99L);
    verifyNoInteractions(paymentProvider, paymentStatusChangedOutbox);
  }

  private static PaymentEntity payment(PaymentStatus paymentStatus) {
    OrderEntity order = new OrderEntity();
    ReflectionTestUtils.setField(order, "id", 42L);
    order.setOrderStatus(OrderStatus.PAYMENT_PROCESSING);
    order.setOrderAmount(new BigDecimal("120000.00"));

    PaymentEntity paymentEntity = new PaymentEntity();
    ReflectionTestUtils.setField(paymentEntity, "id", 99L);
    paymentEntity.setOrder(order);
    paymentEntity.setPaymentMethod(PaymentMethod.EWALLET);
    paymentEntity.setPaymentStatus(paymentStatus);
    return paymentEntity;
  }
}
