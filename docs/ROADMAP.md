# Backend roadmap — one list, business and technical together

> Lead + BA (TASK-054), 2026-12-09. You (the user) code the backend; the Lead writes one guide per step before you start.
> Every step ends **deployed** (from step 3 on) and with 3–5 lines in [`DONE.md`](DONE.md).

## Files

| File | What it holds |
|---|---|
| this file | The order of all steps, where you are now, what each step unlocks |
| [`plan/business-stages.md`](plan/business-stages.md) | B0–B12: goal and demo, endpoints, tables, events, rules, which screens switch to the real backend |
| [`technical-roadmap.md`](technical-roadmap.md) | T1–T15: what you learn and deploy, up to microservices |
| [`plan/api-inventory.md`](plan/api-inventory.md) | ~190 endpoints the web and app call today (mock), by domain, with roles |
| [`plan/api-contract.md`](plan/api-contract.md) | Rules every endpoint copies: `/api`, errors, paging, money, ids, idempotency, auth |
| [`plan/decisions.md`](plan/decisions.md) | G1–G36: gaps and conflicts with the decided answers (all decided 2026-12-09) |
| Guides (`*-guide.md`) | Step-by-step code for the current step; deleted when done (git keeps them) |

## Where you are (2026-12-10)

- **Done:** P0 payment flow (outbox, idempotent consumer, reconciliation, DLT). 26 tests.
- **In progress:** T1 auth. Stage 1 committed; stage 2 started (`pom.xml`, settings, `IdentityProperties`).
- **Blocking now (BA TASK-056):** the test suite is red. Flyway stops at `V5__identity.sql` line 7. Do **step A** next; it fixes this.
  V5 has five bugs, all fixed by step A:
  1. `DEFAULT "ACTIVE"` names a column; it must be `'ACTIVE'`.
  2. `fail_login_cound` should be `failed_login_count`.
  3. `password` should be `password_hash`.
  4. Table `user_role` should be `user_roles`, including its `INSERT`.
  5. `refresh_tokens.expires_at` must be `NOT NULL`.

  Also in `IdentityProperties`: `@NotBlank` on the two `Duration` fields must be `@NotNull`.
- UUID ids (G1) cannot be changed in V5 alone, because `users.id` is `BIGINT` in V1. Step A switches the whole schema at once, before the first deploy.

## The order

Each line is one step. `‖` means two steps can run side by side. "Unlocks" = what the web/app can switch from mock to real.

| # | Step | Kind | You learn | Unlocks / demo |
|---|---|---|---|---|
| A | **B0a Schema switch**: UUID keys, `TIMESTAMPTZ`/`Instant`, `NUMERIC(19,0)`, `CHAR(3)`, V5 fixes (guide: `schema-switch-guide.md`) | Tech | Migrations, UUID keys (time-ordered), why `TIMESTAMPTZ` | Tests green again on the target schema |
| B | **T1 auth stage 2** (rewritten): `/api` prefix, lock everything, 401/403 JSON, permit `/error`, docs | Tech | Spring Security filter chain | `GET /api/orders` → 401 |
| C | **1a API docs: Scalar** ([guide](api-docs-scalar-guide.md)); stage 0 = money as string | Tech | OpenAPI, springdoc, Jackson serializer | FE reads and calls the API at `/scalar` |
| D | **T1 auth stages 3–7** | Tech | JWT, refresh rotation, roles, ownership | Login on web and app |
| E | **B0b Contract baseline** + FE hybrid switch (TASK-055, devs) | Biz | Paging, 422/423/429, idempotency store (Postgres), status history | Admin P0 pages on the real backend; web/app switch per domain |
| 3 | **T2** First deploy + CI + minimal CD | Tech | Docker, GitHub Actions, VPS, Caddy, TLS, backups, secrets | **The app is online** (profile `demo`) |
| 4 | **B1 + T3** Identity complete + Redis (B1a OTP flows, B1b profile/addresses/KYC/staff) | Biz + Tech | Redis, TTL, rate limit, OTP | Register with OTP, forgot password, profile, addresses |
| 5 | **T4a + T5** SQL basics + observability | Tech | `JdbcClient`, pool, metrics, logs, traces | Grafana dashboard, a payment's trace |
| 6 | **B2a + T6** Ledger + wallet + admin ledger | Biz + Tech | Double entry, locks, isolation, `CHECK`, deferred constraints | Wallet + admin ledger, trial balance = 0 |
| 6b | **B2b** Bank-sim + top-up + callback edge cases | Biz | Callbacks, inbox, suspense | Top-up via VietQR reference |
| 7 | **B3** P2P transfers, limits, settings, audit (+ T7 DB user, audit) | Biz | Concurrency tests, step-up OTP, audit trail | Send money, statement, admin settings |
| 8 | **T9-lite** Module boundaries (tables move to module schemas) | Tech | Spring Modulith, events between modules | Test fails on cross-module access |
| 9 | **B4** Catalog read side (+ `EXPLAIN`, GIN/trigram indexes) | Biz | Full-text search (`unaccent`, `pg_trgm`) | Storefront and app browsing on real data |
| 10 | **T4b + T8** Tuning + caching | Tech | Keyset paging, Caffeine/Redis, k6 | k6 report before/after |
| 11 | **T8b** Object storage (MinIO, pinned community release, S3 API only) | Tech | S3 API, presigned URLs, buckets | Uploads of images and video work online |
| 11b | **B5** Sellers, products, moderation (+ T9 full) | Biz | Schema per module, uploads | Seller onboarding with documents → product with photos/video live |
| 12 | **B6** Cart, stock reservation, checkout (+ scheduled jobs, `Clock`) | Biz | Saga as a state machine, conditional updates, `SKIP LOCKED` jobs | Checkout from two sellers; last item race lost cleanly |
| 13 | **B7a** PaymentIntent from Payment + wallet hold/capture + escrow | Biz | Hold/capture, evolving the P0 payment service | Wallet pay end to end |
| 13b | **B7b** VietQR + refunds (wrong amount, late payment, cancel PAID) | Biz | Refund paths | Pay page on real money flow |
| 14 | **T7 rest** Hardening + zero-downtime CD | Tech | OWASP, headers, expand/contract, rollback | Merge → production with no dropped requests |
| 15 | **B8 ‖ T10** Fulfilment + carrier sim ‖ Kubernetes | Biz ‖ Tech | Carrier sim ‖ k3s, Helm, probes | Seller ships, shopper tracks ‖ app on k3s |
| 16 | **B9** Escrow release, commission/VAT, payouts (+ "complete after window" job) | Biz | Settlement, rounding, payouts | Seller net = gross − 5% − VAT, withdraw |
| 17 | **B10** Returns, refunds, disputes | Biz | Partial refunds, deadlines | Return → refund to wallet |
| 18 | **B11 ‖ T11** Notifications ‖ first microservices | Biz ‖ Tech | Strangler fig | notification-service + payment-executor run alone |
| 19 | **T12** Gateway + identity service | Tech | RS256, JWKS, Spring Cloud Gateway | Key rotation without logouts |
| 20 | **B12 ‖ T13–T15** Operations ‖ DB per service, sagas, CQRS, platform | Biz ‖ Tech | Resilience4j, Debezium, OpenSearch, Argo CD, SLOs | P6 demo: faults found and fixed without losing money |

### Server size per phase (one VPS)
| From step | Services on the VPS | RAM |
|---|---|---|
| 3 (T2) | Caddy, web, backend, Postgres, Kafka (+ `kafka-init`) | 4 GB (set `-Xmx` and `KAFKA_HEAP_OPTS`) |
| 4 | + Redis | 4 GB |
| 5 (T5) | + Grafana stack (`otel-lgtm`) | 8 GB |
| 11 (T8b) | + MinIO (+ `s3.<domain>` host) | 8 GB |
| 15 (T10) | k3s: a second node | 2 × 8 GB |

Not in this plan (stay on mock): P4 (card, eKYC tier 2, risk, maker-checker), P5 (ERP), P7 extensions.

### Why this order
- **Schema switch first (A):** UUID ids touch every table and ~56 Java files. Doing it once, before the first deploy, means migrations can still be rewritten (never again after T2).
- **Auth stage 2 before docs (B → C):** the security starter is already in `pom.xml`, so nothing opens until the filter chain exists.
- **B0b with the FE switch (E):** paging, ProblemDetail, the idempotency store and `/api` are used by every later step.
- **Deploy (T2) right after login:** from then on every step is visible online, and CD makes it automatic.
- **Ledger locking (T6) is learned inside B2, not after it:** the lock order and `CHECK`s are the design of the ledger.
- **Module boundaries (T9) before B5:** B5–B8 add six modules. A boundary test written first is cheap; adding it later is hard.
- **Kubernetes and microservices stay away from B7 and B9**, the two riskiest money steps.
- **Microservices only after the modular monolith.** The first services are the ones with no synchronous callers: notification and payment-executor.

## Rules for every step
1. **Contract first:** the endpoint shape comes from `plan/api-inventory.md` and `plan/api-contract.md`, so web/app need no rewrite.
2. **Docs with the code:** every endpoint ships with its OpenAPI annotations (tag, summary, errors, examples), visible in `/scalar`.
3. **Before the guide:** the decisions that step needs (`plan/decisions.md`) must be decided.
4. **Server and proxy grow with the steps:** a step that adds a service or a route updates `deploy/compose.prod.yml` and the Caddyfile (see the table above).
5. **Tests in every step:** a happy path and one failure path on Testcontainers; money steps add a concurrency test.
6. **Step done when:**
   - its demo works on the deployed server;
   - the screens it unlocks are switched to the real backend;
   - `DONE.md` has a short note.
