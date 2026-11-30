package com.example.payment.payment.infrastructure.messaging;

import com.example.payment.shared.application.ResourceNotFoundException;
import org.apache.kafka.common.TopicPartition;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;
import tools.jackson.core.JacksonException;

@Configuration
@ConditionalOnProperty(name = "payment.executor.enabled", havingValue = "true")
public class PaymentExecutorKafkaConfiguration {

  static final String DLT_SUFFIX = ".dlt";

  @Bean
  DefaultErrorHandler kafkaErrorHandler(KafkaTemplate<String, String> kafkaTemplate) {

    DeadLetterPublishingRecoverer recoverer =
        new DeadLetterPublishingRecoverer(
            (kafkaTemplate),
            (record, exeption) ->
                new TopicPartition(record.topic() + DLT_SUFFIX, record.partition()));
    ExponentialBackOffWithMaxRetries backOff = new ExponentialBackOffWithMaxRetries(4);
    backOff.setInitialInterval(1_000L);
    backOff.setMultiplier(2);
    backOff.setMaxInterval(10_000L);

    DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, backOff);
    errorHandler.addNotRetryableExceptions(JacksonException.class, ResourceNotFoundException.class);
    errorHandler.setCommitRecovered(true);
    return errorHandler;
  }
}
