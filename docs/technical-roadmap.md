# Technical roadmap — from a solid monolith to microservices

> Lead, 2026-12-09 (rev. after BA TASK-054). Business stages: [`plan/business-stages.md`](plan/business-stages.md) (B0–B12).
> The one combined order of B and T stages: [`ROADMAP.md`](ROADMAP.md).
> This file is the **technical** track: what you learn, what you build in Jadeway, and what you deploy
> after each stage. Guides are written stage by stage before you code (same rule as before).

## Principles

1. **Basic → advanced, one new idea per stage.** Each stage teaches 1–3 concepts and uses them on a real feature.
2. **Every stage ends deployed.** From T2 on, the app runs online. After each stage something you can
   see changes: a new endpoint, a dashboard, a faster page, a new service.
3. **Monolith first, split later.** Microservices come only after the modules have clean boundaries
   (T9). Splitting a tangled monolith gives you a distributed tangle.
4. **Tech follows business.** Each tech stage is placed right before the business stage that needs it,
   so it is never learned in a vacuum.
5. **Measure before you optimise.** Observability (T5) comes before caching and tuning (T8).

Decision taken here (change it if you disagree): data access is **hybrid**. JPA stays for writing
aggregates with a state machine (Payment, Order, User: `@Version`). Plain SQL with `JdbcClient` is used
for reads, outbox/inbox and the whole ledger.

## Overview

| Level | Stage | You learn | Business stage it serves | Deploy target |
|---|---|---|---|---|
| **0 Done** | T0 | Transactional outbox, idempotent consumer, reconciliation, DLT, Testcontainers | P0 | Local compose |
| **1 Foundation** | T1 | Spring Security, JWT, refresh-token rotation, RBAC | B1 | Local |
| | T2 | Docker images, CI, VPS, reverse proxy + TLS, env secrets | B1 | **First online deploy** (VPS + compose) |
| | T3 | Redis: TTL, atomic ops, rate limiting, OTP | B1 | VPS + Redis |
| | T4a | SQL basics: `JdbcClient`, pool, timeouts, read-only transactions | before B2 | Same |
| | T4b | Postgres tuning: indexes, `EXPLAIN`, keyset paging, 1M-row seed | after B4 | Faster lists |
| **2 Production monolith** | T5 | Observability: metrics, logs, traces (OpenTelemetry), dashboards, alerts | before B2 | + Grafana stack |
| | T6 | Money correctness: isolation levels, row locks, deadlocks, double-entry, idempotency keys | **inside** B2–B3 | Wallet live |
| | T7 | Hardening + zero-downtime delivery: least-privilege DB, headers, expand/contract migrations, rollback | DB user + audit in B3; rest after B7 | Safe CD |
| | T8 | Caching and performance: Caffeine + Redis, invalidation, k6 load tests, virtual threads | after B4 | Catalog under load |
| | T8b | Object storage: MinIO (S3 API), buckets, presigned URLs, image/video limits | before B5 | MinIO on the VPS, uploads work |
| **3 Modular monolith** | T9 | Module boundaries (Spring Modulith), events between modules, versioned event contracts | lite after B3, full during B5–B6 | Same app, clean modules |
| | T10 | Kubernetes basics: pods, deployments, services, ingress, probes, Helm | with B8 | k3s cluster |
| **4 Microservices** | T11 | First extractions: notification + payment executor (strangler fig) | with B11 | 3 deployables |
| | T12 | API gateway, identity service, service-to-service auth (RS256 + JWKS) | after B11 | Gateway in front |
| | T13 | Database per service, sagas (orchestration), resilience (timeouts, retries, circuit breakers) | with B12 | Checkout across services |
| | T14 | CQRS read models, search (OpenSearch), CDC with Debezium | P2 search / P6 | Search service |
| **5 Operate at scale** | T15 | GitOps, autoscaling, SLOs, chaos testing, secrets management | P6 | Self-healing platform |

---

## Level 1 — Foundation

### T1 — Authentication and authorisation *(in progress)*
- **Learn:** filter chain, stateless JWT, refresh-token rotation and reuse detection, password hashing,
  `@PreAuthorize`, ownership checks.
- **Build:** `security-auth-guide.md` stages 2→7.
- **Done when:** web/app log in against the real backend; shopper gets 404 on another shopper's order.

### T2 — First deploy: containers, CI, a server *(new; right after T1)*
- **Learn:** multi-stage Docker builds, image tags, GitHub Actions, a Linux VPS, a reverse proxy with
  automatic TLS (Caddy), environment secrets, Flyway on startup.
- **Build:**
  - CI: on every PR `mvnw verify` (with Testcontainers), web `npm run build`, lint; on `main` push images to GHCR.
  - Minimal CD: after `main` builds, the workflow runs `docker compose pull && up -d` on the VPS over SSH
    (so every later stage deploys itself; T7 adds health gates and rollback).
  - `deploy/compose.prod.yml`: backend, Postgres, Kafka + `kafka-init` (creates the topics), web (static), Caddy.
    Only Caddy publishes ports (80/443); Docker-published ports bypass `ufw`.
  - Turn on the three opt-in flags, or nothing is published or executed on the VPS:
    `PAYMENT_EXECUTOR_ENABLED`, `KAFKA_OUTBOX_PUBLISHER_ENABLED`, `PAYMENT_RECONCILIATION_ENABLED` = `true`.
  - The VPS runs `SPRING_PROFILES_ACTIVE=demo` (G35: dev endpoints, `X-Mock-OTP`, Scalar on).
    Profile `prod` refuses to start with the default JWT secret, an exposed OTP or dev endpoints on.
  - Memory: `-Xmx` for the backend, `KAFKA_HEAP_OPTS` for Kafka (4 GB VPS until T5, see ROADMAP).
  - **Server basics:** `ufw` (22/80/443), SSH keys only, unattended upgrades, Docker log rotation
    (`json-file` `max-size`), a disk-usage alert.
  - **Secrets:** `.env` on the VPS with `chmod 600`; GitHub Actions secrets only for the SSH deploy key and the
    registry; JWT secret ≥ 32 random bytes; unique DB, Redis, MinIO and bootstrap-admin passwords; nothing baked
    into images; the bootstrap admin changes the password at first login (G25).
  - **Domain and TLS:** DNS records `app.<domain>` (later `s3.<domain>` in T8b, optional `grafana.<domain>`);
    ports 80/443 open so Caddy gets certificates; the app uses the HTTPS API URL (`EXPO_PUBLIC_API_URL`).
    The app runs against the VPS as an Expo web export behind Caddy, or in Expo Go with the public URL.
  - **Backups:** nightly compressed `pg_dump` (7 daily + 4 weekly) copied **off** the VPS, plus one restore drill
    into a scratch database. Kafka and Redis are not backed up (the outbox lives in Postgres; OTPs are disposable).
    `pg_dump` before each deploy too: Flyway cannot roll back, so migrations stay backward-compatible from now on.
    Until T7 a deploy may drop a few requests.
  - Caddy sets `X-Forwarded-For`; the backend uses `server.forward-headers-strategy=native` (rate limits per real IP).
  - Cost: write down the VPS size and monthly price per phase (ROADMAP table) before you buy.
- **Done when:** `https://<your-domain>` serves the web app, which logs in against the real backend.
  You redeploy with one command (`docker compose pull && up -d`).

### T3 — Redis
- **Learn:** key–value thinking, TTL, `INCR`/Lua atomicity, fixed vs sliding window rate limits,
  fail-open vs fail-closed.
- **Build:** `redis-otp-rate-limit-guide.md` stages 1→6, plus shared rules:
  - one short prefix per use (`otp:`, `rl:`), every key has a TTL;
  - `maxmemory` set; client timeout 200–500 ms.
- **Deploy:** Redis on the VPS (password, internal network only).
- **Done when:** register with OTP works online; 21 wrong logins from one IP → 429.

### T4 — SQL and Postgres in depth (T4a before B2, T4b after B4)
- **Learn:**
  - `JdbcClient`, named parameters, row → record mapping;
  - B-tree and composite indexes, reading `EXPLAIN (ANALYZE, BUFFERS)`;
  - keyset vs offset paging;
  - Hikari pool sizing, `statement_timeout`, N+1 and how to spot it.
- **Build:**
  - **T4a:** D1 pool + timeouts + `readOnly` transactions;
  - D2 `JdbcClient` conventions and the first SQL repository test;
  - **T4b:** D3 order/payment/catalog lists → keyset paging;
  - D4 outbox/inbox → `JdbcClient` (`on conflict do nothing`);
  - D5 index migrations;
  - turn on `pg_stat_statements`.
- **Done when:** every list endpoint uses an index (no seq scan on big tables); a seed of 1M orders
  still lists in < 50 ms.

## Level 2 — Production-ready monolith

### T5 — Observability
- **Learn:** the three signals (metrics, logs, traces), RED/USE methods, OpenTelemetry, trace context
  through Kafka headers, alerting on symptoms.
- **Build** (roadmap Task 6):
  - Micrometer metrics: outbox age, consumer lag, DLT count, pool usage;
  - JSON logs with `traceId`, PII masked;
  - OpenTelemetry Java agent;
  - health groups (DB vs Kafka);
  - 1 dashboard + 3 alerts, sent somewhere you read (e-mail or a chat webhook), plus a free outside uptime ping on `/actuator/health`;
  - data growth: a retention job (e.g. 14 days) for published `outbox_events` and old `consumed_events`; Kafka `log.retention.hours` set in compose.
- **Deploy:** Grafana + Prometheus + Loki + Tempo on the VPS (the `grafana/otel-lgtm` image is the
  simplest start).
- **Done when:** you open one payment's trace and see HTTP → outbox → Kafka → executor → provider.

### T6 — Money correctness (ledger and wallet)
- **Learn:**
  - isolation levels (read committed vs repeatable read vs serializable);
  - `SELECT … FOR UPDATE`, lock ordering, deadlock detection;
  - double-entry bookkeeping;
  - `CHECK` constraints;
  - constraint triggers and deferred constraints (journal debits = credits at commit);
  - (idempotency keys are already taught in B0b: Postgres, never only Redis, because an eviction would allow a double charge).
- **Build:**
  - ledger in plain SQL: journal insert-only, balance rows updated in the same transaction, accounts
    locked by id order;
  - wallet top-up / P2P / statement;
  - `Idempotency-Key` on money endpoints (the store is built in B0).
- **Tests:** 100 concurrent transfers → no negative balance, trial balance = 0.
- **Done when:** the P1 demo passes online.

### T7 — Hardening and zero-downtime delivery
- **Learn:** least privilege, OWASP API Top 10, security headers/CORS, audit trails,
  expand/contract migrations, rolling restarts, feature flags.
- **Build:**
  - separate DB users for the app and for Flyway;
  - CORS / security headers;
  - actuator lock-down;
  - audit log table;
  - OWASP dependency-check in CI;
  - CD: GitHub Actions deploys `main` to the VPS after tests, with a health-check gate and rollback to
    the previous tag.
- **Done when:** a merge reaches production without manual steps and without dropped requests.

### T8 — Caching and performance
- **Learn:** cache-aside, TTL + jitter, invalidation after commit, stampede protection, L1 vs L2
  cache, load testing, virtual threads (Java 21).
- **Build:**
  - Caffeine for config/categories;
  - Redis `@Cacheable` for product/shop with `AFTER_COMMIT` eviction;
  - hit-ratio metrics;
  - k6 scripts for browse + checkout;
  - try `spring.threads.virtual.enabled=true` and compare.
- **Rule:** never cache money (balances, payment status, stock at checkout).
- **Done when:** a k6 report before/after caching, and a written note on what changed and why.

### T8b — Object storage with MinIO *(user decision G15, 2026-12-09)*
- **Learn:** object storage vs database vs disk, the S3 API, buckets and policies, presigned URLs (the
  browser uploads straight to storage, the backend never streams the bytes), content-type and size checks,
  lifecycle rules for abandoned uploads.
- **Build:**
  - `minio` service in `docker-compose.yml` (local) and `deploy/compose.prod.yml` (VPS): data volume,
    root user from env, healthcheck, console only on the internal network;
  - an init job creating buckets `product-media` (public read), `seller-documents` and `return-evidence`
    (private);
  - **Image:** the open-source MinIO repo is archived (last release `RELEASE.2025-10-15T17-29-55Z`). Pin that release
    for local, Testcontainers and the demo VPS (user decision 2026-12-10, option a). It gets no more security fixes:
    a demo-only risk. Code talks to the **plain S3 API only** (AWS SDK v2, path-style), so the store can be swapped.
  - The init job also creates a **service account** limited to the three buckets; the backend uses that key, never root.
  - **Two S3 clients:** an internal one (`http://minio:9000`) for stat/delete, and a presigner set to the **public**
    host, because a presigned URL is signed for one host. Locally the presigner uses `http://localhost:9000`;
    on the VPS `https://s3.<domain>` → Caddy → MinIO `:9000` with the Host header kept. Caddy's `/media/` path
    rewrite is fine for public reads but breaks signatures, so uploads never go through it.
  - CORS for the web origin: MinIO sets it server-wide (`MINIO_API_CORS_ALLOW_ORIGIN`), not per bucket.
  - backend: `POST /api/uploads/presign` (contract item 14, api-inventory §1.13) and an `uploads` table
    (owner, purpose, bucket, key, content type, size, status PENDING → ATTACHED).
  - **Where limits are enforced:** (1) at presign: purpose allowed for the role, type and declared size, then
    `Content-Type` and `Content-Length` are signed into the URL so the PUT must match; (2) at attach: `statObject`
    checks size and type against the upload row and sniffs the magic bytes (jpg/png/webp/mp4/pdf); on failure the
    object is deleted and the API answers 422.
  - limits (one table, same constants as the mock): images ≤ 5 MB (jpg/png/webp; product ≤ 9, return ≤ 5);
    one product video ≤ 50 MB mp4 (H.264/AAC, ≤ 60 s, no transcoding; poster = first image); seller documents
    ≤ 10 MB (images + PDF).
  - **Private reads:** detail responses return `{objectKey, name, contentType, size, url, expiresAt}` where `url` is
    a 5-minute presigned GET made only after the normal ownership or role check. A private URL is never stored.
  - **Cleanup:** the job deletes PENDING uploads older than 24 h **and** ATTACHED objects no longer referenced
    (replaced images, deleted products); a bucket lifecycle rule is the backup.
  - Known limit: no thumbnails (lists load full images). Later: resize on attach or `imgproxy`.
  - Backups: `mc mirror` of `seller-documents` and `return-evidence` off the VPS. Disk: estimate the worst case per
    1,000 products before turning video on.
  - Testcontainers MinIO in the tests; Caddy serves the public bucket under `/media/`.
- **Done when:** a seller uploads a product photo and a short video from the web, the product page shows them,
  and a private document cannot be opened without a fresh presigned link.

## Level 3 — Modular monolith

### T9 — Module boundaries and event contracts
- **Learn:** bounded contexts, modular monolith, published events vs internal calls, contract
  versioning.
- **Build:**
  - Spring Modulith on the existing packages (`customer`, `order`, `payment`, `product`, `notification`,
    plus `wallet`/`ledger`/`catalog` from P1–P2);
  - a test that fails on forbidden cross-module access;
  - modules talk through events or a small public API only;
  - one Postgres **schema per module**, with no cross-schema joins: a migration moves the V1–V5 tables out of `public` (`ALTER TABLE … SET SCHEMA`) and each module sets its `search_path`;
  - versioned event envelope + JSON Schema tests (roadmap Task 3).
- **Done when:** the module test is green, and each module could be moved out without touching
  another module's tables.

### T10 — Kubernetes basics
- **Learn:**
  - pod / deployment / service / ingress;
  - readiness vs liveness probes, resource requests/limits;
  - ConfigMap/Secret;
  - Helm charts.
- **Build:** k3s on the VPS (or a second one), a Helm chart for the backend, Postgres/Kafka/Redis via
  charts or kept on compose at first, ingress with TLS (cert-manager).
- **Done when:** the same app runs on k3s; killing the backend pod causes no visible outage (2 replicas).

## Level 4 — Microservices

### T11 — First extractions (strangler fig)
- **Learn:** strangler fig pattern, independent deploys, eventual consistency, shared-nothing data.
- **Build:**
  1. **notification-service:** only consumes events, no synchronous callers. Lowest risk.
  2. **payment-executor:** already a Kafka consumer with its own inbox. It moves out with its tables.
- A shared `platform` library: envelope, outbox, inbox, tracing (published to GitHub Packages).
- **Done when:** both run as separate deployments; stopping one does not stop checkout from accepting
  orders, and work resumes when it comes back.

### T12 — Gateway and identity
- **Learn:** API gateway, edge auth vs service auth, asymmetric keys, JWKS, client credentials.
- **Build:**
  - identity-service: users, login, tokens, RS256 with `kid` rotation, `/.well-known/jwks.json`;
  - Spring Cloud Gateway in front (routing, rate limit, CORS);
  - other services validate tokens with the JWKS only.
- **Done when:** the web app talks only to the gateway; rotating the signing key logs nobody out.

### T13 — Database per service, sagas, resilience
- **Learn:**
  - saga orchestration vs choreography, compensation;
  - timeouts / retries / circuit breakers / bulkheads (Resilience4j);
  - idempotent commands across services.
- **Build:**
  - wallet-ledger service and order/checkout service;
  - checkout saga orchestrator: reserve stock → hold wallet → confirm, or compensate;
  - chaos test: kill wallet mid-saga.
- **Done when:** the P2 demo (two buyers, last item) passes across services with no lost money after
  restarts.

### T14 — CQRS, search and CDC
- **Learn:** read models, change data capture, Debezium vs polling outbox (see the decision record in
  `kafka-transactional-outbox-roadmap.md`), search indexing.
- **Build:** catalog search in OpenSearch fed by events or Debezium; an order-history read model.
- **Done when:** a product edit shows in search within seconds, and the search can be rebuilt from scratch.

## Level 5 — Operate at scale

### T15 — Platform operations
- **Learn:** GitOps, autoscaling, SLO/SLI and error budgets, chaos engineering, secret management.
- **Build:**
  - Argo CD syncing Helm values from git;
  - HPA on CPU/lag;
  - SLOs for checkout and payment latency;
  - scheduled chaos (kill pods, delay Kafka);
  - SOPS or Vault for secrets;
  - DLT replay tool with audit;
  - runbooks (roadmap Task 8).
- **Done when:** the P6 demo passes: injected faults are found by alerts and fixed without losing money.

---

## Order with the business stages

See [`ROADMAP.md`](ROADMAP.md): one list of every step, B and T stages together.

## Per stage, same rhythm

1. The Lead writes `backend/docs/<stage>-guide.md`: concepts first (short), then steps with full code
   and a check after each step.
2. You build it on a branch, run the check, and commit.
3. Deploy it, and write 3–5 lines in `DONE.md`: what you learned and the link or screenshot.
4. The guide is deleted (git keeps it) and the row is ticked here.
