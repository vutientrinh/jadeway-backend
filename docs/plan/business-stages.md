# Business stages B0–B12 — what the backend builds, in order

> Source: BA analysis TASK-054 (2026-12-09), reviewed by the Lead. Plan index: [`../README.md`](../README.md).

Each stage = one guide, written by the Lead before you code. Endpoints: [`api-inventory.md`](api-inventory.md). Rules for every endpoint: [`api-contract.md`](api-contract.md). Open questions: [`decisions.md`](decisions.md) (G-numbers). The full order with the technical stages: [`../ROADMAP.md`](../ROADMAP.md).

### Earlier numbering
The short B1–B6 list from the first technical roadmap is replaced by B0–B12. Rough mapping: old B1 = B0+B1 · B2 = B2 · B3 = B2+B3 · B4 = B4–B7 · B5 = B8–B10 · B6 = B11–B12.

Every stage: **contract first** (shapes from `api-inventory.md`), `Idempotency-Key` on money POSTs, ProblemDetail errors, Testcontainers tests (a happy path + one failure path), deploy, then 3–5 lines in `DONE.md`.

### B0a — Schema switch (ROADMAP step A, one evening) — guide: [`../schema-switch-guide.md`](../schema-switch-guide.md)
- **Goal:** the target schema before the first deploy: UUID v7 keys (G1), `TIMESTAMPTZ` + `Instant` (G32), `NUMERIC(19,0)`, `orders.currency CHAR(3)` (G5), V5 fixed. Tests green again.
- Rewrites V1–V5 once (allowed only because nothing is deployed). After T2, never again.

### B0b — Contract baseline and the P0 admin (ROADMAP step E, 0.5–1 week) — the "make the clients talk" stage
- **Goal / demo:** open the admin web against the real backend: dashboard (counts by status), customers/products/orders/payments lists with filters and paging, payment detail with status history, event monitor. Create an order → pay → watch COMPLETED (the P0 demo in `docs/product/roadmap.md`).
- **Endpoints:** api-inventory §1.5 complete: `/products` (rename), `PageResponse` + filters on all lists, `GET /payments/summary`, `GET /payments/{id}/history`, `GET /outbox-events`. ProblemDetail with `fieldErrors` + 422/423/429 types (decision G4), `Idempotency-Key` filter + table (decision G34, `api-contract.md` item 7). Already done earlier: `/api` prefix (auth stage 2.4), money serializer (Scalar guide stage 0).
- **Throwaway on purpose (R-07):** `/orders` and `/payments` get only the minimum the P0 pages need; they die in B7a (G14). `payment_status_history` and `/outbox-events` survive.
- **Tables:** `payment_status_history` (new), `idempotency_keys` (new).
- **Events:** none new (existing `payment.requested.v1`, `payment.status-changed.v1`).
- **Rules:** `business-rules.md` §1 (money, idempotency). `kafka-transactional-outbox-roadmap.md` open tasks.
- **You learn (taught in this guide, not later):** the idempotency store (request hash, insert-first with `ON CONFLICT`, stored response, cleanup job), and half a page of transaction and row-lock basics.
- **Switch to real:** web admin P0 pages, together with TASK-055 (FE hybrid switch: Vite rewrite removed, admin lists paged, `Idempotency-Key` on the P0 payment form). App: nothing.
- **Deps:** auth stages 2–7 (step D): idempotency is scoped by user, so it needs a principal.

### B1 — Identity (1.5–2 weeks)
- **Goal / demo:** register a phone → OTP → log in on web and app → refresh survives 15 min → forgot password → 5 wrong passwords lock 15 min → 21 wrong from one IP → 429 → shopper gets 404 on another shopper's order → staff `admin` logs into the admin web. Deployed on the VPS.
- **Endpoints:** api-inventory §1.1 all (+ staff creation, G25). Google sign-in only if the user keeps it (decision G26).
- **Tables:** `users` (+kyc_tier, full_name, dob, id_number), `user_roles`, `refresh_tokens`, `social_identities` (V5 exists — see §6 bugs), `addresses`, `login_devices`, `sms_messages` (sim SMS outbox so the learner can read OTPs on a deployed server, G7). OTP + attempt counters in Redis (T3).
- **Events:** `identity.events` → `UserRegistered`, `KycTierChanged` (producer identity; consumers: wallet in B2, notification later).
- **Rules:** §4 (tier table, step-up, 5 wrong → 15 min lock, new device OTP); IAM-01…05, 07, 09; KYC-01/02.
- **Switch to real:** web+app login/register/OTP/forgot, then `/me`, profile, addresses. Everything else stays mock (FE hybrid switch, ROADMAP step 0).
- **Deps:** T1, T2, T3. Do T2 *before* the OTP half so OTP is tested online. On the VPS the OTP comes back in `X-Mock-OTP` because the VPS runs profile `demo` (G35); `prod` refuses it.
- **Optional split:** B1a = OTP flows (the Redis guide), B1b = profile, addresses, KYC, staff, sim SMS inbox.

### B2 — Ledger, wallet, bank-sim, top-up (2 weeks) — the "P1 core", built as **B2a + B2b**
- **B2a:** ledger + wallet + admin ledger read; demo = trial balance = 0. **B2b:** bank-sim module + top-up + the 4 callback edge cases.
- **Goal / demo:** KYC tier 1 opens a wallet → create a bank-sim account, top up 500,000 via VietQR reference → balance changes only after the bank callback → duplicate callback credits once → admin sees journal lines and trial balance difference = 0.
- **Endpoints:** api-inventory §1.2 (`/wallets/me`, `/transactions`, `/top-ups`, `/top-ups/{id}`, `/wallets/me/qr`), api-inventory §1.3, api-inventory §1.4 ledger/wallet read (`/admin/ledger/*`, `/admin/wallets*`, `/admin/wallet-operations`).
- **Tables:** `ledger_accounts` (chart 1010…5020), `journal_entries`, `journal_lines` (insert-only; `CHECK` debit XOR credit; deferred constraint or app check sum = 0), `account_balances` (version, `CHECK` balance ≥ 0 except system), `wallets`, `topups`, bank-sim: `bank_accounts`, `bank_transfers`, `bank_callbacks` (own outbox), `suspense` + `ops_cases` for unknown references.
- **Events:** `banksim.events` → `IncomingTransferReceived` (producer bank-sim; consumer wallet via inbox) ; `wallet.events` → `WalletOpened`, `TopUpCompleted` ; `ledger.events` → `JournalPosted`. `KycTierChanged` → open wallet.
- **Rules:** §2 (double entry, immutable, derived balance), §3 (open at tier 1, top-up credits only after confirmation, 15 min TTL), flow F1, F2 and its 4 edge cases (wrong amount, unknown reference, duplicate callback, callback after expiry).
- **Switch to real:** wallet home → top-up screen + bank-sim console → admin ledger explorer + trial balance → admin wallets.
- **Deps:** T4 (JdbcClient part) and T6 (locks, isolation, `CHECK`) are **inside** this stage, not after (see ROADMAP \"Why this order\"). T5 before it.

### B3 — Money moves between people (1.5 weeks)
- **Goal / demo:** two users: A sends 120,000 to B (by phone lookup/QR); a > 2,000,000 transfer asks for OTP; limits per tier block the 21st transfer of the day; 100 concurrent transfers → no negative balance; statements correct; admin freezes a wallet; changing a setting writes an audit row.
- **Endpoints:** api-inventory §1.2 recipients/lookup, contacts, transfers, confirm; statement export (decision G27); api-inventory §1.4 freeze/unfreeze, `/admin/settings` GET/PUT, `/admin/audit-logs`.
- **Tables:** `transfers`, `step_up_challenges` (or reuse the OTP service with purpose), `system_settings` (+ history), `audit_log` (immutable, who/when/what/before/after).
- **Events:** `wallet.events` → `TransferCompleted`; notification consumer optional later.
- **Rules:** §4 limits (per transaction, monthly outflow, max balance, 20 outgoing/day), §2 balance ≥ 0, F7 (risk holds are P4, not here), RSK-01, RSK-04.
- **Switch to real:** web+app send-money flow, statement, admin settings/audit/freeze.
- **Deps:** T6 (finish: concurrency tests), T7 partly (audit table, least-privilege DB user) — move the audit table to here from T7 (see ROADMAP \"Why this order\").

### B4 — Catalog read side (1.5 weeks)
- **Goal / demo:** a public storefront on the real backend: home with campaigns/deals, category tree with counts, search with filters/sort/paging (accent-insensitive Vietnamese), product page with variants, shop page. Seed 3 sellers/40 products by migration (sellers can't self-serve until B5).
- **Endpoints:** api-inventory §1.6 all. `GET /campaigns`.
- **Tables:** `sellers` (basic), `categories` (parent, slug, icon, commission_rate), `products`, `product_variants`, `product_images` (`url` to static seed files under `/media/seed/…`; B5 adds `object_key`), `product_attributes`, `inventory` (`on_hand` seeded, `reserved` = 0; B6 adds reservations, so no stock data migration later); `pg_trgm` + `unaccent` indexes; counters `sold_count`, rating columns (seeded, G17).
- **Seeds:** demo sellers and products live in a `db/demo` Flyway location that only profile `demo` (and `dev`) turns on, so a later `prod` gets no demo data.
- **You learn here:** `EXPLAIN`, GIN and trigram indexes (needed for search now; tuning stays in T4b).
- **Events:** `catalog.events` → `ProductPublished`, `PriceChanged` (producer commerce; consumers: none yet, used by T14 search later).
- **Rules:** category filter includes children; LIVE only; `compareAtPrice`; stock shown = `on_hand − reserved`.
- **Switch to real:** storefront home → categories → search → PDP → shop page (web), the same for app tabs. Cart still mock.
- **Deps:** T9-lite done. T4b (tuning, keyset paging, k6) and T8 (cache) come **after** this stage.

### B5 — Sellers: onboarding, product management, moderation (2 weeks)
- **Goal / demo:** a new seller completes 5 onboarding steps → admin approves → seller creates a product with variants → submits → admin approves → it appears in search; seller bank holder ≠ owner name → rejected.
- **Endpoints:** api-inventory §1.10 onboarding, products, settings; api-inventory §1.11 sellers (approve/reject/suspend/reinstate/commission), categories CRUD, moderation. `/admin/customers` can wait to B11.
- **Tables:** `seller_onboarding` (steps JSON + status), `seller_documents` (`upload_id` → `object_key`, bucket, content_type, size), `seller_members` (owner/staff), `product_moderation`, `admin_audit` (reuse B3 `audit_log`, G29). Files in MinIO (decision G15, step T8b): product images and the one product video in `product-media`, shop logo/banner under `product-media/shops/`, seller ID images and documents (images + PDF) in `seller-documents`, all via `POST /api/uploads/presign` (api-inventory §1.13, contract item 14).
- **Events:** `catalog.events` → `SellerApproved`, `SellerSuspended`, `ProductPublished/Hidden`. SellerApproved → open seller wallet (consumer in wallet, §3 "seller wallet opened at seller approval").
- **Rules:** §3, §4 "Seller (business)" tier; CAT-01…05; commission rate precedence (decision G9).
- **Switch to real:** seller onboarding → seller products → admin sellers/categories/moderation.
- **Deps:** T9 (module boundaries) **before** this stage (see ROADMAP \"Why this order\"), T8 caching in parallel.

### B6 — Cart, quote, stock reservation, checkout with a simulated payment (2 weeks)
- **Goal / demo:** shopper adds items from two sellers → quote with per-seller shipping → checkout creates 1 parent order + 2 seller orders, reserves stock for 15 min → a second shopper buying the last unit loses cleanly (409/422, nothing oversold) → an unpaid order expires and releases stock → double click on pay creates one order. Payment outcome is driven by the dev `simulate` endpoint.
- **Endpoints:** api-inventory §1.7 `/cart*`, `/checkout/quote`, `/checkout`, `/payment-intents/{id}` + `cancel`, dev `simulate`; api-inventory §1.8 shopper orders list/summary/detail/cancel (PENDING_PAYMENT only).
- **Tables:** `carts`, `cart_items`, `inventory` gets `reserved` use + `version` (the table exists since B4), `stock_movements`, `stock_reservations` (TTL), `parent_orders`, `seller_orders`, `seller_order_items` (price/variant/commission-rate snapshot), `order_timeline`, `payment_intents` (status CREATED…EXPIRED, expires_at), `daily_sequences` (order numbers).
- **Events:** `order.events` → `CheckoutStarted`, `OrderPlaced`, `OrderCancelled`; `inventory.events` → `StockReserved`, `StockReservationFailed`, `StockReleased`; `payment.events` → `PaymentIntentCreated`, `PaymentExpired`. Orchestrate the saga as a **state machine in one process** (decision G33).
- **Rules:** §5 (one parent + seller orders, 15 min TTL, price lock, auto-cancel), §6 states, F3 (without wallet), ORD-01…06, 08, FUL-01/02.
- **`payment_intents` is a new table** here, with simulated outcomes. B7a then moves the P0 executor (outbox, inbox, reconciliation, DLT) onto it and retires `payments`, `/payments` and the P0 payment screens.
- **Wallet pay stays "demo" until B7a:** the pay page uses dev `simulate`; say so in the web.
- **Notifications:** serve `/me/notifications` as a read derived from real orders (same shape as the mock), so the bell does not go empty before B11.
- **You learn here:** scheduled jobs with `SKIP LOCKED` and an injected `Clock` (the 15-min expiry), used again in B8–B10.
- **Switch to real:** cart → checkout (quote + place) → pay page (poll with simulate) → "My orders" list/summary/detail. Order matters: cart before checkout (checkout reads the real cart).
- **Deps:** T8 (never cache stock at checkout), T9 done. `Idempotency-Key` store from B0 is mandatory.

### B7 — Real payments: wallet hold/capture, VietQR, escrow (2 weeks), built as **B7a + B7b**
- **B7a:** PaymentIntent takes over the P0 executor + wallet hold/capture + escrow (wallet pay end to end). **B7b:** VietQR + the refund paths (wrong amount, late payment, cancel PAID).
- **Goal / demo:** pay with wallet (OTP over 2,000,000) → money moves Dr 2010 / Cr 2030 per seller order → pay by VietQR through bank-sim → wrong amount refunds to source → payment that arrives after expiry is refunded, never lost → failed payment keeps orders pending and "Pay again" works within the reservation → cancel a PAID order → refund to wallet.
- **Endpoints:** api-inventory §1.7 `confirm`, `/me/orders/{id}/pay`, cancel of PAID orders (api-inventory §1.8). Evolve the existing `Payment` executor (outbox, inbox, reconciliation, DLT) into `PaymentIntent` (decision G14).
- **Tables:** `wallet_holds`, escrow lines per seller order (journal lines tagged with `seller_order_id`), `payment_attempts` (idempotency key per attempt), `refunds`.
- **Events:** `payment.events` → `PaymentRequiresAction`, `PaymentSucceeded`, `PaymentFailed`, `RefundSucceeded`; `wallet.events` → `HoldPlaced`, `HoldReleased`; `ledger.events` → `JournalPosted`; `settlement.events` → `EscrowFunded`. Consumers: commerce (orders → PAID, reservation committed).
- **Rules:** §6 (hold → capture; retries never double charge), §2 standard entries (pay with wallet), F3 timeouts, "payment success after order cancelled → auto refund".
- **Switch to real:** pay page, wallet checkout, VietQR + bank-sim console link, `GET /wallets/me` heldAmount.
- **Deps:** T6 (locking), T5 (trace a payment), T2 minimal CD done (T7 rest comes after B7); `payment-executor` keeps the provider port for card in P4.

### B8 — Seller fulfilment and carrier sim (1.5–2 weeks)
- **Goal / demo:** seller sees new paid order → confirm → pack → hand over → carrier sim moves SHIPPED → DELIVERED (speed control) → shopper "track" timeline and "received"; 24 h no confirmation → auto-cancel and refund; seller dashboard numbers match; low-stock list; stock adjust with movements log. Admin marketplace orders with saga view and cancel.
- **Endpoints:** api-inventory §1.10 dashboard, orders, inventory, `/seller/orders/{id}/{action}`; api-inventory §1.8 `confirm-received`; api-inventory §1.11 marketplace-orders, `/admin/marketplace-audit` merged (decision G29).
- **Tables:** `shipments`, `shipment_events`, `carrier_sim_config`.
- **Events:** `shipping.events` → `ShipmentCreated`, `PickedUp`, `InTransit`, `Delivered`, `DeliveryFailed`; `order.events` → `SellerOrderConfirmed`; `inventory.events` → `StockShipped`.
- **Rules:** §5 seller states, 24 h confirm; F4 steps 1–2; ORD-07/09, FUL-03/04. `confirm-received` only records `receivedConfirmedAt` (G12); COMPLETED comes from the B9 job.
- **Switch to real:** seller orders → seller dashboard/inventory/settings → shopper tracking → admin marketplace orders.
- **Deps:** T10 (k8s) may run here as the technical track; do not start T11 extractions in this stage.

### B9 — Escrow release, commission/VAT, seller finance, payouts (2 weeks)
- **Goal / demo:** fast-forward the clock → window passes → escrow released: seller net = gross − 5% − VAT; settlement line shows journal reference; seller withdraws to bank-sim; bank-sim rejects a payout → reversal.
- **Endpoints:** **new contract needed** (no mock): `GET /seller/finance` (balance, pending escrow, settlements), `GET /seller/finance/settlements/{id}`, `POST /seller/payouts` (OTP, Idem-Key), `GET /seller/payouts`, bank-sim payout endpoint(s), dev `POST /dev/clock/advance`. Lead to write the contract and the matching mock first.
- **Tables:** `settlements`, `settlement_lines`, `payouts`, `seller_receivable` (decision G20), `clock_offset` (dev).
- **The "complete after window" job lives here (G12):** a daily job moves DELIVERED orders past the return window to COMPLETED and emits `OrderCompleted`, which triggers the escrow release.
- **Events:** `settlement.events` → `EscrowReleased`, `SettlementPosted`, `PayoutRequested`, `PayoutCompleted`; `banksim.events` → `PayoutAccepted`, `PayoutRejected`.
- **Rules:** §7 (settlement line, min 50,000, fee 0, > 50M approval → G16), §2 entries (release, withdraw, confirm payout), rounding half-up (decision G9, G10), F4 steps 3–4, F6.
- **Switch to real:** seller finance + withdraw (after the mock exists); admin settlement report.
- **Deps:** T6 (entries, rounding tests), T11 (notification-service extraction) after.

### B10 — Returns, refunds, disputes (1.5–2 weeks)
- **Goal / demo:** shopper returns 1 of 2 lines → seller approves → confirms goods received → partial refund to wallet instantly; seller rejects → shopper escalates → support decides REFUND or RELEASE; 48 h seller deadline auto-approves; open return blocks escrow release.
- **Endpoints:** api-inventory §1.9 all, with refund via the B7 refund service. Photos through `POST /api/uploads/presign` (purpose `RETURN_PHOTO`).
- **Tables:** `returns`, `return_items`, `return_timeline`, `return_messages`, `disputes`, return photos (≤ 5, images only, 5 MB each; no video in this plan) in MinIO bucket `return-evidence` (decision G15). Readers: the shopper (own return), the seller (own shop), AD/SU/FI.
- **Events:** `return.events` → `ReturnRequested`, `ReturnApproved`, `ReturnReceived`, `DisputeOpened`, `DisputeResolved`; `payment.events` → `RefundSucceeded`.
- **Rules:** §8, F5, RET-01…03, PAY-05; returnable rule (7 days config, G12).
- **Switch to real:** shopper returns (web + app) → seller returns → admin returns.
- **Deps:** B9 (release blocked by open return), T13 later re-uses this saga.

### B11 — Notifications, customer 360, audit merge (1 week)
- **Goal / demo:** bell icon + unread count on web/app driven by events; mark read; seller gets "new order"; admin customer 360.
- **Endpoints:** api-inventory §1.8 `/me/notifications*`, api-inventory §1.11 `/admin/customers*`; seller/admin notification feeds (decision G22).
- **Tables:** `notifications`, `notification_preferences`, `sms/email/push` sim outbox (reuse `sms_messages`).
- **Events:** consumes `notification.commands` and domain events; producer: any.
- **Rules:** NOT-01/02, seller settings `notifications{newOrder,lowStock,payout}`.
- **Deps:** T11 extracts this as the first microservice (it only consumes events), so build it as a **pure consumer with its own tables** from day one.

### B12 — Operations (P6 summary, 2 weeks; not in the mocks)
Reconciliation (F9) with bank-sim statement file, DLT replay with audit, consumer lag, attempts counter, event monitor v2, runbooks. Deps T5, T13–T15. Needs its own contract (no mock) — write it when B9 is done.

### Out of this plan (stay mock): P4 (card, eKYC, withdraw limits, risk, maker-checker), P5 (ERP), P7. The mock lets web/app keep showing them.
