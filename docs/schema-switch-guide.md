# Step A: schema switch (B0a)

> Lead, 2026-12-10, from BA report TASK-056 (C-01 to C-05, L-07). One evening.
> You write the code; this guide gives every change. Do it **before** auth stage 2 and before the first deploy (T2).

## Big picture

Today the schema has `BIGINT` ids, `TIMESTAMP` without a zone, money as `NUMERIC(19,2)`, `orders.currency` as a number, and V5 does not run. That last one is why every Spring-context test is red.

After this step:

| Thing | Before | After | Decision |
|---|---|---|---|
| Primary and foreign keys | `BIGINT` identity | `UUID`, made by the app as UUID v7 (time-ordered) | G1 |
| Times | `TIMESTAMP` + `LocalDateTime` | `TIMESTAMPTZ` + `Instant` | G32 |
| Money | `NUMERIC(19,2)` | `NUMERIC(19,0)` (whole VND) | G5 |
| `orders.currency` | `NUMERIC(19,2)` + `BigDecimal` | `CHAR(3) NOT NULL DEFAULT 'VND'` + `String` | G5 |
| `order_items.quantity` | `BIGINT` + `Long` | `INT` + `Integer` | G5 |
| `outbox_events.aggregate_id` | `BIGINT` | `UUID` | G1 |
| V5 | 5 bugs | names match `UserEntity` | C-02 |

### Why we may rewrite V1–V5 (only this once)

Flyway checks every applied migration's checksum, so editing a migration that already ran somewhere breaks that database. Here it is allowed **once**:

- V1–V4 only ever ran on your local Docker disk and in Testcontainers, which starts empty each time.
- V5 never applied anywhere: it fails at line 7.
- Nothing is deployed yet. T2 is the first deploy.

After T2, never edit an applied migration again. Add a new `V6__...` instead.

### Why UUID v7 and not random UUIDs

A random UUID (v4) puts every new row at a random place in the primary-key index, so inserts touch many pages. A UUID v7 starts with the time in milliseconds, so new keys land at the end of the index, almost like a sequence. Hibernate 7.4 (your version) makes them with `@UuidGenerator(style = VERSION_7)`.

Postgres 17 has no `uuidv7()` function (it comes in 18). The columns therefore get `DEFAULT gen_random_uuid()` only as a fallback, for raw SQL inserts in tests. The app always sends its own v7 id.

### Why `Instant` + `TIMESTAMPTZ`

`LocalDateTime` has no zone. Today it is UTC only because `JadewayBackendApplication.main` forces the JVM zone. `Instant` is one exact point in time, and `TIMESTAMPTZ` stores exactly that. The bug class "the server ran in another zone" disappears.

---

## Stage 0: reset the local database

```powershell
cd C:\WorkSpace\Code\jadeway\backend
docker compose down -v      # -v deletes the Postgres volume (local demo data only)
```

**Check:** `docker volume ls` no longer lists the backend Postgres volume.

---

## Stage 1: rewrite the migrations

Replace each file's whole content.

### `src/main/resources/db/migration/V1__baseline_domain.sql`

```sql
CREATE TABLE users (
    id            UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    first_name    VARCHAR(255) NOT NULL,
    last_name     VARCHAR(255) NOT NULL,
    email         VARCHAR(255) NOT NULL,
    phone_number  VARCHAR(255) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL,
    is_active     BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT uk_users_email UNIQUE (email)
);

CREATE TABLE products (
    id                   UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    product_name         VARCHAR(255),
    product_description  TEXT,
    unit_price           NUMERIC(19, 0),
    created_at           TIMESTAMPTZ  NOT NULL,
    updated_at           TIMESTAMPTZ  NOT NULL,
    is_active            BOOLEAN      NOT NULL DEFAULT TRUE
);

CREATE TABLE orders (
    id            UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    order_code    VARCHAR(255),
    order_status  VARCHAR(32),
    order_amount  NUMERIC(19, 0),
    currency      CHAR(3)        NOT NULL DEFAULT 'VND',
    customer_id   UUID           NOT NULL,
    created_at    TIMESTAMPTZ    NOT NULL,
    updated_at    TIMESTAMPTZ    NOT NULL,
    is_active     BOOLEAN        NOT NULL DEFAULT TRUE,
    CONSTRAINT fk_orders_customer FOREIGN KEY (customer_id) REFERENCES users (id)
);
CREATE INDEX idx_orders_customer_id ON orders (customer_id);

CREATE TABLE order_items (
    id          UUID           PRIMARY KEY DEFAULT gen_random_uuid(),
    quantity    INT,
    price       NUMERIC(19, 0),
    order_id    UUID           NOT NULL,
    product_id  UUID           NOT NULL,
    created_at  TIMESTAMPTZ    NOT NULL,
    updated_at  TIMESTAMPTZ    NOT NULL,
    is_active   BOOLEAN        NOT NULL DEFAULT TRUE,
    CONSTRAINT fk_order_items_order   FOREIGN KEY (order_id)   REFERENCES orders (id),
    CONSTRAINT fk_order_items_product FOREIGN KEY (product_id) REFERENCES products (id)
);
CREATE INDEX idx_order_items_order_id   ON order_items (order_id);
CREATE INDEX idx_order_items_product_id ON order_items (product_id);

CREATE TABLE payments (
    id              UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    payment_method  VARCHAR(32),
    payment_status  VARCHAR(32),
    order_id        UUID         NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT fk_payments_order    FOREIGN KEY (order_id) REFERENCES orders (id),
    CONSTRAINT uk_payments_order_id UNIQUE (order_id)
);
```

The comment "known bug: should be a currency code" is gone, because the bug is fixed.

### `V2__outbox_events.sql`

```sql
CREATE TABLE outbox_events (
    id                UUID          PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id          UUID          NOT NULL,
    aggregate_type    VARCHAR(64)   NOT NULL,
    aggregate_id      UUID          NOT NULL,
    event_type        VARCHAR(128)  NOT NULL,
    topic             VARCHAR(255)  NOT NULL,
    event_key         VARCHAR(255)  NOT NULL,
    payload           JSONB         NOT NULL,
    status            VARCHAR(32)   NOT NULL,
    available_at      TIMESTAMPTZ   NOT NULL,
    published_at      TIMESTAMPTZ,
    lease_owner       VARCHAR(128),
    lease_expires_at  TIMESTAMPTZ,
    retry_count       INTEGER       NOT NULL DEFAULT 0,
    last_error        VARCHAR(1000),
    created_at        TIMESTAMPTZ   NOT NULL,
    updated_at        TIMESTAMPTZ   NOT NULL,
    is_active         BOOLEAN       NOT NULL DEFAULT TRUE,
    CONSTRAINT uk_outbox_events_event_id UNIQUE (event_id)
);

-- Publisher looks for PENDING rows that are due, oldest first
CREATE INDEX idx_outbox_events_pending
    ON outbox_events (available_at, created_at)
    WHERE status = 'PENDING';

-- Publisher reclaims IN_PROGRESS rows whose lease has expired
CREATE INDEX idx_outbox_events_expired_lease
    ON outbox_events (lease_expires_at, created_at)
    WHERE status = 'IN_PROGRESS';
```

### `V3__consumed_events.sql`

```sql
CREATE TABLE consumed_events (
    id             UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    consumer_name  VARCHAR(128) NOT NULL,
    event_id       UUID         NOT NULL,
    consumed_at    TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uk_consumed_events_consumer_event UNIQUE (consumer_name, event_id)
);
```

### `V4__payment_execution.sql`

No change.

### `V5__identity.sql`

This version fixes all five bugs:
1. `'ACTIVE'` with single quotes;
2. `failed_login_count`;
3. `password_hash`;
4. table `user_roles`;
5. `expires_at NOT NULL`.

It also switches the ids to UUID and the times to `TIMESTAMPTZ`.

```sql
ALTER TABLE users
    ALTER COLUMN first_name   DROP NOT NULL,
    ALTER COLUMN last_name    DROP NOT NULL,
    ALTER COLUMN email        DROP NOT NULL,
    ALTER COLUMN phone_number DROP NOT NULL,
    ADD COLUMN password_hash      VARCHAR(255),
    ADD COLUMN status             VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    ADD COLUMN failed_login_count INT         NOT NULL DEFAULT 0,
    ADD COLUMN locked_until       TIMESTAMPTZ,
    ADD CONSTRAINT uk_users_phone_number UNIQUE (phone_number);

CREATE TABLE user_roles (
    user_id UUID        NOT NULL,
    role    VARCHAR(32) NOT NULL,
    CONSTRAINT pk_user_roles      PRIMARY KEY (user_id, role),
    CONSTRAINT fk_user_roles_user FOREIGN KEY (user_id) REFERENCES users (id)
);

INSERT INTO user_roles (user_id, role) SELECT id, 'SHOPPER' FROM users;

CREATE TABLE refresh_tokens (
    id          UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID        NOT NULL,
    token_hash  VARCHAR(64) NOT NULL,
    family_id   UUID        NOT NULL,
    expires_at  TIMESTAMPTZ NOT NULL,
    revoked_at  TIMESTAMPTZ,
    created_at  TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_refresh_tokens_hash UNIQUE (token_hash),
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES users (id)
);
CREATE INDEX idx_refresh_tokens_family ON refresh_tokens (family_id);
CREATE INDEX idx_refresh_tokens_user   ON refresh_tokens (user_id);

CREATE TABLE social_identities (
    id          UUID         PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id     UUID         NOT NULL,
    provider    VARCHAR(32)  NOT NULL,
    subject     VARCHAR(255) NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uk_social_identities_provider_subject UNIQUE (provider, subject),
    CONSTRAINT fk_social_identities_user FOREIGN KEY (user_id) REFERENCES users (id)
);
```

**Check:** `docker compose up -d postgres`, then `.\mvnw.cmd -q flyway:info` if you use the plugin. Otherwise wait for stage 5: the tests run Flyway on a fresh container.

---

## Stage 2: `BaseEntity`, the root of the switch

`shared/domain/BaseEntity.java`:

```java
package com.example.jadeway.shared.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.UuidGenerator;

@Getter
@MappedSuperclass
public abstract class BaseEntity {
  @Id
  @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
  protected UUID id;

  @Column(nullable = false, updatable = false)
  protected Instant createdAt;

  @Column(nullable = false)
  protected Instant updatedAt;

  @Column(nullable = false)
  protected boolean isActive = true;

  @PrePersist
  protected void onCreate() {
    Instant now = Instant.now();
    createdAt = now;
    updatedAt = now;
  }

  @PreUpdate
  protected void update() {
    updatedAt = Instant.now();
  }

  public void deactivate() {
    isActive = false;
  }
}
```

**Why there is no `@GeneratedValue`:** in Hibernate 7, `@UuidGenerator` alone marks the id as generated. The id is `null` until `persist`, so Spring Data's `save()` still sees the entity as new and calls `persist`, not `merge`.

From here the compiler shows you every place to change: `.\mvnw.cmd -q compile` lists them.

---

## Stage 3: entities

### `OrderEntity`: currency becomes a code

Replace `private BigDecimal currency;` with:

```java
  @JdbcTypeCode(SqlTypes.CHAR)
  @Column(nullable = false, length = 3)
  private String currency = "VND";
```

Imports: `org.hibernate.annotations.JdbcTypeCode`, `org.hibernate.type.SqlTypes`. `@JdbcTypeCode(SqlTypes.CHAR)` tells Hibernate that the column is `char(3)`, so `ddl-auto=validate` accepts `CHAR(3)` (by default it expects `varchar`).

Then fix every place that set or read a `BigDecimal` currency: `.\mvnw.cmd -q compile` shows them.

### `OrderItemEntity`

`private Long quantity;` → `private Integer quantity;`

Then the chain that carries it:
- `CreateOrderItemRequest(@NotNull UUID productId, @NotNull @Positive Integer quantity)`;
- `CreateOrderItemCommand(UUID productId, Integer quantity)`;
- `OrderView.OrderItemView(UUID productId, Integer quantity, BigDecimal price)`;
- `OrderResponse.OrderItemResponse(UUID productId, Integer quantity, BigDecimal price)`.

### `UserEntity`: lock time becomes `Instant`

```java
  private Instant lockedUntil;

  public boolean isLocked(Instant now) {
    return lockedUntil != null && lockedUntil.isAfter(now);
  }

  public void recordFailedLoginCount(Instant now, int maxAttempts, Duration lockDuration) {
    failedLoginCount++;
    if (failedLoginCount >= maxAttempts) {
      failedLoginCount = 0;
      lockedUntil = now.plus(lockDuration);
    }
  }
```

Replace `import java.time.LocalDateTime;` with `import java.time.Instant;`.

### `ConsumedEventEntity` (does not extend `BaseEntity`)

```java
  @Id
  @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
  private UUID id;

  @Column(name = "event_id", nullable = false)
  private UUID eventId;

  @Column(name = "consumed_at", nullable = false)
  private Instant consumedAt;

  public static ConsumedEventEntity of(String consumerName, UUID eventId) {
    ConsumedEventEntity entity = new ConsumedEventEntity();
    entity.consumerName = consumerName;
    entity.eventId = eventId;
    entity.consumedAt = Instant.now();
    return entity;
  }
```

Remove the `GeneratedValue` and `GenerationType` imports. `JpaDataConsumedEventRepository extends JpaRepository<ConsumedEventEntity, UUID>`.

### `OutboxEventEntity`

- `private UUID aggregateId;`, and the parameter `UUID aggregateId` in both `pending(...)` methods.
- `availableAt`, `publishedAt`, `leaseExpiresAt` → `Instant`.
- `event.availableAt = Instant.now();`
- `claim(String owner, Instant expiresAt)`, `markPublished(Instant publishedAt)`, `reschedule(Instant availableAt, String error)`.

---

## Stage 4: everything that carries an id

Do it with **one rule**: every id that was `Long` becomes `UUID`, plus `import java.util.UUID;`. The compiler finds the rest.

| Where | Change |
|---|---|
| Repositories (Spring Data) | `JpaRepository<XEntity, Long>` → `JpaRepository<XEntity, UUID>` in `JpaDataUserRepository`, `JpaDataOrderRepository`, `JpaDataPaymentRepository`, `JpaDataProductRepository`, `JpaDataOutboxEventRepository`, `JpaDataConsumedEventRepository` |
| Repository ports and adapters | `findById(UUID id)`, `existsByEmailAndIdNot(String, UUID)`, `existsByOrderId(UUID)`, `findActiveById(@Param("id") UUID id)`, `findActiveByIdWithDetails`, `findByIdWithOrder`, `findByIdAndStatusAndLeaseOwner(UUID id, ...)` |
| Services | every `Long id`, `Long customerId`, `Long orderId`, `Long paymentId` parameter (`UserService`, `OrderService`, `PaymentService`, `ProductService`, `PaymentExecutionServiceImpl`, `PaymentReconciliationService(Impl)`, `PaymentProvider`, `StubPaymentProvider`) |
| Controllers | `@PathVariable UUID id`. A bad id like `/orders/abc` now gives **400** (type mismatch) instead of a lookup. `ApiExceptionHandler` has no handler for this yet: add the one below. |
| Requests, responses, views, commands, events | `CustomerResponse`, `CustomerView`, `OrderResponse`, `OrderView`, `CreateOrderRequest.customerId`, `UpdateOrderRequest.customerId`, `CreateOrderCommand.customerId`, `CreatePaymentRequest.orderId`, `PaymentResponse`, `PaymentView`, `ProductResponse`, `ProductView`, `ExecutePaymentCommand.paymentId`, `PaymentRequestedEvent`, `PaymentStatusChangedEvent` |
| `PaymentReconciliationService` | `List<UUID> findDuePaymentIds(int limit)`, and the JPQL `findIdsDueForReconciliation` returns `List<UUID>` |
| `ResourceNotFoundException` | constructor `(String resource, Object id)`, so it serves `UUID` now and any key type later |
| `OutboxEventRepository` | `markPublished(UUID eventId, ...)`, `recordPublishFailure(UUID eventId, ...)` |

### `ApiExceptionHandler`: bad UUID in the path → 400

```java
  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  public ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException exception) {
    ProblemDetail problem = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);
    problem.setTitle("Invalid parameter");
    problem.setDetail("'" + exception.getName() + "' has an invalid value");
    return problem;
  }
```

Import `org.springframework.web.method.annotation.MethodArgumentTypeMismatchException`. Without it, `GET /orders/abc` falls to the default 500 path.

### `EventEnvelope`: the wire contract

```java
public record EventEnvelope<T>(
    UUID eventId,
    String eventType,
    UUID aggregateId,
    String occurredAt,
    String traceId,
    T payload) {
```

In JSON, `aggregateId` changes from a number to a string. Keep the event type versions (`...v1`) as they are, because there is no consumer outside this app and nothing was ever deployed. Write this in the class Javadoc:

```java
 * <p>2026-12-10: aggregateId switched from Long to UUID before the first deploy (step A); no
 * outside consumer existed, so the v1 event types were kept.
```

`savedPayment.getId().toString()` (the Kafka key) still works: it becomes the UUID string.

---

## Stage 5: times, `LocalDateTime` → `Instant`

| File | Change |
|---|---|
| `OutboxEventRepository`, `JpaOutboxEventRepository` | every `LocalDateTime` parameter → `Instant` |
| `JpaDataOutboxEventRepository.findPublishableEventsForUpdate(@Param("now") Instant now, ...)` | The native query stays the same: Postgres compares `TIMESTAMPTZ` with the `Instant` parameter |
| `OutboxEventPublisher` | `Instant now = Instant.now();`, `markPublished(event.getId(), leaseOwner, Instant.now())`, `Instant.now().plus(retryDelay)` |
| `PaymentRepository`, `JpaPaymentRepository`, `JpaDataPaymentRepository.findIdsDueForReconciliation` | `Instant retryBefore, Instant stuckBefore` |
| `PaymentReconciliationServiceImpl.findDuePaymentIds` | `Instant now = Instant.now();` (`minus(Duration)` works the same) |

**Check:** `rg LocalDateTime src/main/java` prints nothing.

You may keep `TimeZone.setDefault(UTC)` in `JadewayBackendApplication`: it does no harm, and logs stay in UTC.

---

## Stage 6: `IdentityProperties`

On the two `Duration` fields, replace `@NotBlank` with `@NotNull` (`jakarta.validation.constraints.NotNull`). `@NotBlank` is for strings only. Once auth stage 2.3 registers the class, `@NotBlank` on a `Duration` fails at startup.

---

## Stage 7: tests

### `JadewayBackendApplicationTests`

No change. It still expects versions `1`–`5`, and now they apply.

### `PaymentExecutorKafkaIntegrationTest` and `PaymentFailureHandlingIntegrationTest`

- `Long paymentId` / `customerId` / `productId` / `orderId` → `UUID`.
- `returning id`, `Long.class` → `UUID.class`.
- The raw `insert into users/products/orders` still works without an `id`, because of the `DEFAULT gen_random_uuid()` fallback.
- The `orders` insert must not set `currency`; the default `'VND'` fills it.
- `paymentVersion(...)` keeps `Long.class`: `version` is still a `BIGINT`.
- Amounts like `new BigDecimal("120000.00")` are stored as `120000`. The stub compares with `compareTo`, so the timeout amount `7777000.00` still matches `7777000`.

### `OutboxEventEntityTest`

`LocalDateTime` → `Instant` (`Instant.now().plusSeconds(60)` instead of `plusMinutes(1)`).

### `OutboxEventPublisherTest`

The ids were `101L`. Use one fixed UUID:

```java
  private static final UUID EVENT_ROW_ID = UUID.fromString("0190b6c8-0000-7000-8000-000000000101");
```

Then:
- `eq(101L)` → `eq(EVENT_ROW_ID)`;
- `any(LocalDateTime.class)` → `any(Instant.class)`;
- set the id on the test entity where it was `101L`. The id field is `protected` in `BaseEntity`, so use `ReflectionTestUtils.setField(event, "id", EVENT_ROW_ID)`.

### Other unit tests

`PaymentExecutionServiceImplTest`, `PaymentReconciliationServiceImplTest`, `PaymentServiceImplTest`, `StubPaymentProviderTest`: replace `1L`-style ids with `UUID` constants in the same way.

---

## Stage 8: format and run

```powershell
cd C:\WorkSpace\Code\jadeway\backend
.\mvnw.cmd spotless:apply
.\mvnw.cmd test
```

**Done when:**
- [ ] All tests green (was red at V5). `JadewayBackendApplicationTests` shows V1–V5 applied.
- [ ] `rg "LocalDateTime|Long id|Long>" src/main/java` finds nothing about ids or times. `version` and `retry` are allowed.
- [ ] `docker compose up -d --build`, then create a customer, product, order and payment with curl:
  - the ids in the JSON are UUID strings that start with the same time prefix;
  - the payment reaches `COMPLETED`.
- [ ] In psql, `select pg_typeof(created_at) from orders limit 1;` → `timestamp with time zone`.
- [ ] `DONE.md` gets 3 lines: schema on UUID v7, `TIMESTAMPTZ`, VND as `NUMERIC(19,0)` + `CHAR(3)`, V5 fixed.

**Commit (you run it):**
```powershell
git add backend
git commit -m "refactor(backend): switch schema to UUID v7 ids, timestamptz and whole-VND money"
```

## What comes next

Step B is auth stage 2, rewritten:
- `/api` prefix via `addPathPrefix(forBasePackage)`;
- `/error` permitted;
- docs pages permitted.

The Lead updates `security-auth-guide.md` for UUID and `Instant` before you start it.
