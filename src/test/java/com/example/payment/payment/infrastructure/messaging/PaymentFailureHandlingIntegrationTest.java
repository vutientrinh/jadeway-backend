package com.example.payment.payment.infrastructure.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.testcontainers.shaded.org.awaitility.Awaitility.await;

import com.example.payment.KafkaTestcontainersConfiguration;
import com.example.payment.TestcontainersConfiguration;
import com.example.payment.payment.application.PaymentProvider;
import com.example.payment.payment.application.PaymentService;
import com.example.payment.payment.domain.PaymentMethod;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@SpringBootTest(
    properties = {
      "payment.outbox.publisher.enabled=true",
      "payment.executor.enabled=true",
      "payment.provider.stub.latency=0s",
      "payment.provider.stub.timeout-amount=7777000",
      "payment.reconciliation.enabled=true",
      "payment.reconciliation.fixed-delay=500ms",
      "payment.reconciliation.retry-after=0s"
    })
@Import({TestcontainersConfiguration.class, KafkaTestcontainersConfiguration.class})
class PaymentFailureHandlingIntegrationTest {
  private static final String REQUEST_TOPIC = "payment.requested.v1";
  private static final String DEAD_LETTER_TOPIC = "payment.requested.v1.dlt";
  private static final Duration TIMEOUT = Duration.ofSeconds(30);

  @Autowired private PaymentService paymentService;
  @Autowired private JdbcTemplate jdbcTemplate;
  @Autowired private KafkaTemplate<String, String> kafkaTemplate;
  @Autowired private ConsumerFactory<String, String> consumerFactory;
  @MockitoSpyBean private PaymentProvider paymentProvider;

  @Test
  void lostProviderResponseIsResolvedByReconciliationWithoutSecondCharge() {
    Long paymentId = createPayment(new BigDecimal("7777000.00"));
    await().atMost(TIMEOUT).until(() -> "COMPLETED".equals((paymentStatus(paymentId))));
    assertThat(orderStatusOfPayment(paymentId)).isEqualTo("PAID");
    verify(paymentProvider, times(1)).charge(eq(paymentId), any(), any(), any());
    verify(paymentProvider, atLeastOnce()).findByIdempotencyKey("payment-" + paymentId);
    assertThat(statusEvents(paymentId))
        .containsExactly("PROCESSING", "RECONCILIATION_REQUIRED", "COMPLETED");
  }

  //
  @Test
  void poisonMessagesGoesToDeadLetterTopic() throws Exception {
    kafkaTemplate.send(REQUEST_TOPIC, "poison", "this is not json").get();
    try (Consumer<String, String> consumer =
        consumerFactory.createConsumer("dlt-check-" + UUID.randomUUID(), null)) {
      consumer.subscribe(List.of(DEAD_LETTER_TOPIC));
      ConsumerRecord<String, String> parked =
          KafkaTestUtils.getSingleRecord(consumer, DEAD_LETTER_TOPIC, TIMEOUT);
      assertThat(parked.key()).isEqualTo("poison");
      assertThat(parked.value()).isEqualTo("this is not json");
    }
  }

  private List<String> statusEvents(Long paymentId) {
    return jdbcTemplate.queryForList(
        """
                      select payload -> 'payload' ->> 'nextStatus' from outbox_events
                      where event_type = 'payment.status-changed.v1' and aggregate_id = ?
                      order by id
                      """,
        String.class,
        paymentId);
  }

  private String orderStatusOfPayment(Long paymentId) {
    return jdbcTemplate.queryForObject(
        "select o.order_status from orders o join payments p on p.order_id = o.id where p.id = ?",
        String.class,
        paymentId);
  }

  private String paymentStatus(Long paymentId) {
    return jdbcTemplate.queryForObject(
        "select payment_status from payments where id = ?", String.class, paymentId);
  }

  private Long createPayment(BigDecimal amount) {
    String unique = UUID.randomUUID().toString();

    Long customerId =
        jdbcTemplate.queryForObject(
            """
                      insert into users ( first_name, last_name, email, phone_number, created_at, updated_at)
                      values ('Test', 'User',?,'0900000000', now(), now()) returning id


                      """,
            Long.class,
            unique + "@example.com");

    Long productId =
        jdbcTemplate.queryForObject(
            """
                      insert into products (product_name, product_description, unit_price,created_at, updated_at)
                      values('Coffee','Beans',?,now(),now()) returning id
                      """,
            Long.class,
            amount);

    Long orderId =
        jdbcTemplate.queryForObject(
            """
              insert into orders(order_code,order_status,order_amount, customer_id, created_at,updated_at)
              values(?,'PENDING',?,?,now(),now()) returning id
              """,
            Long.class,
            "ORD-" + unique,
            amount,
            customerId);

    jdbcTemplate.update(
        """
        insert into order_items (quantity, price,order_id, product_id,created_at,updated_at)
        values (1,?,?,?,now(),now())
""",
        amount,
        orderId,
        productId);
    return paymentService.createPayment(orderId, PaymentMethod.EWALLET).id();
  }
}
