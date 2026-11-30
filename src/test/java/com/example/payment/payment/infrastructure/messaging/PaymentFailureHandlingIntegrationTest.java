package com.example.payment.payment.infrastructure.messaging;

import com.example.payment.KafkaTestcontainersConfiguration;
import com.example.payment.TestcontainersConfiguration;
import com.example.payment.payment.application.PaymentProvider;
import com.example.payment.payment.application.PaymentService;
import com.example.payment.payment.domain.PaymentMethod;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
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
