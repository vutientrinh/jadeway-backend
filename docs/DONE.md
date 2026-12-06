# Backend — what is done

> Updated 2026-12-05. Plan and remaining work: [`README.md`](README.md). Roadmap detail: `kafka-transactional-outbox-roadmap.md`.
> Stack: Spring Boot 4.1, PostgreSQL 17 (Flyway), Kafka, Testcontainers. 26 tests green.

## The one rule

A provider **timeout is "unknown", not "failed"**. Never charge again and never mark it FAILED:
look the result up by the idempotency key (`payment-{id}`).

## Flow as built

```
POST /payments
  one DB transaction: Payment(PENDING) + Order -> PAYMENT_PROCESSING + outbox row payment.requested.v1
        |
outbox publisher (polling, SKIP LOCKED, leases) -> Kafka payment.requested.v1 (key = paymentId)
        |
payment executor (consumer)
  TX1  inbox dedup, PENDING -> PROCESSING (+ status event)
       provider.charge(key = payment-{id})            <- no DB transaction open
  TX2  PROCESSING -> COMPLETED | FAILED | RECONCILIATION_REQUIRED (+ status event + inbox row)
        |
reconciliation job (every 10 s)
  RECONCILIATION_REQUIRED (> 30 s) and PROCESSING (> 5 min)
  provider.findByIdempotencyKey -> COMPLETED / FAILED     (lookup only, never a charge)

poison message (bad JSON, unknown payment) -> payment.requested.v1.dlt
```

## Finished

| Task | Delivered |
| --- | --- |
| 0 Baseline | Flyway owns the schema (V1 domain, V2 outbox, V3 inbox, V4 payment execution); `ddl-auto=validate`; context test on Testcontainers |
| 1 Atomic event | `createPayment` writes payment, order change and `payment.requested.v1` outbox row in one transaction |
| 2 Outbox publisher | `SKIP LOCKED` claim, leases, `acks=all`, idempotent producer, capped backoff with jitter; off by default (`payment.outbox.publisher.enabled`) |
| 4 Payment executor | Idempotent consumer: inbox `(consumer_name, event_id)`, state guards, `@Version`, stable provider key, stub provider |
| 5 Reconciliation + DLT | `RECONCILIATION_REQUIRED`, `ProviderOutcomeUnknownException`, provider lookup, scheduled job, dead letter topic with exponential back-off (1, 2, 4, 8 s); no migration |
| 7 (part 1) Tests | Kafka integration tests: duplicate delivery never charges twice; lost provider response resolved with one charge; poison message reaches the DLT |

## Configuration to know

| Property | Default | Meaning |
| --- | --- | --- |
| `payment.outbox.publisher.enabled` | `false` | turns the outbox publisher on |
| `payment.executor.enabled` | `false` | turns the Kafka consumer on |
| `payment.provider.stub.latency` | `2s` | stub provider delay |
| `payment.provider.stub.decline-above` | `10000000` | amounts above this are declined |
| `payment.provider.stub.timeout-amount` | `7777000` | this exact amount is charged but the response is "lost" |
| `payment.reconciliation.enabled` | `false` (true in docker-compose) | turns the job on |
| `payment.reconciliation.retry-after` / `stuck-after` | `30s` / `5m` | keep `stuck-after` far above a normal charge |

## Known limits (still true)

No authentication or ownership checks, no API idempotency key, no marketplace / wallet / ledger APIs,
no metrics or alerts, no DLT replay tool, no attempt counter on reconciliation retries.
