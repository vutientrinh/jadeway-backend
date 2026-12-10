# API inventory — what the web and app call today (mock)

> Source: BA analysis TASK-054 (2026-12-09), reviewed by the Lead. Plan index: [`../README.md`](../README.md).

Every endpoint the web (`frontend/src/mocks`), the app (`apps/src/lib/api.ts`) and `tools/mock-server` use, grouped by domain. The **Backend** column says what exists today. Each row is built in the stage named in [`business-stages.md`](business-stages.md).

Legend. Roles: **P** public · **SH** shopper · **SO** seller owner/staff · **AD** ADMIN · **FI** FINANCE · **SU** SUPPORT · **ST** any staff. Backend column: **yes** built · **part** exists but different shape · **no**. "Web" = `frontend/src/features/<x>`; "App" = `apps/app/<x>`. Money = whole-VND decimal string. All lists = `PageResponse` unless noted. Base path `/api` in clients (see G2).

### 1.1 Identity and profile — web `banking` (auth, profile, addresses, KYC), App `(auth)`, `(tabs)` profile
| Method + path | Request → response (short) | Roles | Backend |
| --- | --- | --- | --- |
| POST `/auth/register` | `{phone,password}` → `{otpId,resendAvailableAt,expiresAt}` + header `X-Mock-OTP` (mock-only) | P | part (guide returns tokens directly; no OTP yet) |
| POST `/auth/otp/resend` | `{otpId}` → new OTP challenge; 422 expired, 429 too soon (60 s) | P | no |
| POST `/auth/otp/verify` | `{otpId,code}` → `{accessToken,refreshToken,user}`; purposes register/login | P | no |
| POST `/auth/login` | `{login,password}` → tokens, or `{otpRequired,otpId,…}` on new device (`X-Mock-Device`); 401 bad creds, 423 locked | P | part (guide stage 4; no device OTP) |
| POST `/auth/refresh` | `{refreshToken}` → new pair (old one dead); 401 | P | part (guide) |
| POST `/auth/logout` | `{refreshToken}` → 204 | any | part (guide) |
| POST `/auth/password/forgot` · `/auth/password/reset` | `{phone}` → OTP challenge · `{otpId,code,newPassword}` → 204 | P | no |
| POST `/auth/social/google` | `{idToken}` → tokens (guide-only; **no client, no feature ID**, see G26) | P | part (guide) |
| GET `/me` | → `User {id,phone,email,fullName,roles[],kycTier,status}` | any | part (guide) |
| PUT `/me/profile` | `{fullName,email}` → User | SH | no |
| PUT `/me/password` | `{currentPassword,newPassword}` → 204; 422 | SH | no |
| POST `/me/kyc/tier1` | `{fullName,dateOfBirth,idNumber}` → User (kycTier=1) → opens wallet | SH | no |
| GET/POST `/me/addresses`, PUT/DELETE `/me/addresses/{id}` | `Address {id,recipient,phone,address,isDefault}`; first = default; delete default promotes next | SH | no |
Staff accounts (IAM-05, forced password change) have **no mock endpoint** (G25).

### 1.2 Wallet, top-up, transfer — web `banking`, App `wallet`
| Method + path | Request → response | Roles | Backend |
| --- | --- | --- | --- |
| GET `/wallets/me` | → `{id,status,currency,ledgerBalance,heldAmount,availableBalance,kycTier,limits{perTransaction,maxBalance,monthlyOutflow,monthlyOutflowUsed}}`; 404 if tier 0 | SH | no |
| GET `/wallets/me/transactions?type&direction&from&to&page&size` | `PageResponse<Txn> + summary{totalIn,totalOut}`; Txn `{id,type,direction,status,amount,balanceAfter,reference,note,counterparty?,createdAt,journalId,timeline[]}` (pending top-ups included) | SH | no |
| GET `/wallets/me/transactions/{id}` | → Txn detail | SH | no |
| POST `/wallets/me/top-ups` (Idem-Key) | `{amount,method:"VIETQR"}` → `{id,reference,amount,status,qrPayload,expiresAt,createdAt}`; poll | SH | no |
| GET `/top-ups/{id}` | → top-up (PENDING→COMPLETED/EXPIRED) | SH | no |
| GET `/wallets/recipients/lookup?q=<phone>` | → masked recipient `{userId,maskedName,…}`; 404 | SH | no |
| GET `/wallets/me/contacts` | → recent counterparties | SH | no |
| POST `/wallets/me/transfers` (Idem-Key) | `{recipientUserId,amount,note}` → `{id,status:"COMPLETED"}` or `{id,status:"OTP_REQUIRED",otpId,…}` (> otpThreshold) | SH | no |
| POST `/transfers/{id}/confirm` (Idem-Key) | `{otpId,code}` → `{id,status}` | SH | no |
| GET `/wallets/me/qr` | → `{payload,userId,maskedName}` | SH | no |
Statement CSV/PDF export (WAL-05) has **no endpoint** in the mock (G27).

### 1.3 Bank-sim console (B) — web `banking` bank-sim page. **No auth in the mock** (G28)
| Method + path | Request → response | Backend |
| --- | --- | --- |
| GET/POST `/bank-sim/accounts` | list · `{ownerName}` → account `{id,accountNo,ownerName,balance}` | no |
| POST `/bank-sim/accounts/{id}/deposit` (Idem-Key) | `{amount}` → account | no |
| GET/POST `/bank-sim/transfers` | list · `{fromAccountId,amount,toReference | toAccountNo}` (Idem-Key) → `{id,status:PROCESSING|COMPLETED,reference}` (+ delayed callback to platform) | no |
| GET/PUT `/bank-sim/failure-config` | `{delayMs,declineRate,duplicateCallback}` | no |
Missing vs SIM-02/06: payout receiving, statement file (P3/P6).

### 1.4 Admin banking — web `banking` admin pages
| Method + path | Notes | Roles | Backend |
| --- | --- | --- | --- |
| GET `/admin/wallets`, `/admin/wallets/{id}` | plain **array**, filters ownerType/status/q (G3) | ST | no |
| POST `/admin/wallets/{id}/freeze` · `/unfreeze` | `{reason ≥3 chars}` | AD, FI | no |
| GET `/admin/wallet-operations` | array, filters type/status/q | ST | no |
| GET `/admin/ledger/accounts` · `/admin/ledger/journals` · `/admin/ledger/journals/{id}` · `/admin/ledger/trial-balance` | array (journals) · `{debits,credits,difference}` | ST | no |
| GET `/admin/audit-logs` | array; **separate** from `/admin/marketplace-audit` (G29) | ST | no |
| GET/PUT `/admin/settings` | `{tier1MaxBalance,tier1PerTransaction,tier1MonthlyOutflow,tier2…,otpThreshold,topUpTtlMinutes(1–120)}`; PUT audited | read ST, write AD, FI | no |

### 1.5 Legacy P0 admin (learning module) — web `customers`, `products`, `orders`, `payments`, `dashboard`, `events`
| Method + path | Notes | Backend |
| --- | --- | --- |
| `/customers` CRUD, `/products` CRUD, `/orders` CRUD (+`status`,`customerId`,`q` filters, `PageResponse`) | mock is **paginated + filtered** | part (`/customers`, `/orders`; **`/product` singular**; plain `List`, no paging) |
| `/payments` list/get/create, PATCH `/payments/{id}/status` | state machine PENDING→PROCESSING\|FAILED, PROCESSING→COMPLETED\|FAILED, COMPLETED→REFUNDED | part (adds RECONCILIATION_REQUIRED, which the mock/web do not know, G8) |
| GET `/payments/summary?from&to` | `{currency,totalAmount,totalCount,byStatus[],daily[]}` | no |
| GET `/payments/{id}/history` | `[{status,changedAt,source:SYSTEM|MANUAL}]` | no |
| GET `/outbox-events` (+get) | filters status/eventType; `{id,eventType,aggregateType,aggregateId,status,attempts,…}` | no (table exists, no API) |

### 1.6 Catalog (public) — web `storefront`, `catalog`; App `(tabs)`, `categories`, `search`, `product`, `shop`
| Method + path | Notes | Backend |
| --- | --- | --- |
| GET `/campaigns` | `Campaign[]` (`docs/product/api/campaigns.md`) | no |
| GET `/catalog/categories` | flat 2-level list `{id,slug,name,parentId,iconName,attributes?,productCount?}` | no |
| GET `/catalog/home` | `{banners[],deals[],recommended[],categories}` (banners shape ≠ campaigns, G30) | no |
| GET `/catalog/products?q&category&minPrice&maxPrice&minRating&sellerSlug&sort&page&size` | `PageResponse<ProductSummary>`; parent category includes children | no |
| GET `/catalog/products/{slug}` | `ProductDetail` (LIVE only, else 404) | no |
| GET `/catalog/sellers/{slug}` | shop page data | no |

### 1.7 Cart and checkout — web `commerce`, App `checkout`, `pay`, `order-success`
| Method + path | Notes | Roles | Backend |
| --- | --- | --- | --- |
| GET `/cart` · POST `/cart/items` · PATCH/DELETE `/cart/items/{id}` | grouped by seller; qty > stock → 422; items `available`, `maxQuantity`, `priceChangedFrom?` | SH | no |
| POST `/checkout/quote` | `{cartItemIds,addressId,shippingOptionIds?,voucherCode?}` → groups, shipping options, totals, `walletAvailable`, `warnings` | SH | no |
| POST `/checkout` (Idem-Key) | `{cartItemIds,addressId,shippingOptionIds,paymentMethod:WALLET|VIETQR,notes?}` → `{parentOrderId,orderNumber,sellerOrders[],paymentIntent}` | SH | no |
| GET `/payment-intents/{id}` · POST `…/confirm` (OTP, Idem-Key) · POST `…/cancel` | `PaymentIntent {id,parentOrderId,orderNumber,method,status,amount,expiresAt,reference?,qrPayload?,otpRequired?,otpId?,failureReason?}` | SH | no |
| POST `/dev/payment-intents/{id}/simulate` | `{outcome}`; **dev only** | dev | no |
| POST `/me/orders/{parentOrderId}/pay` | `{paymentMethod}` → new intent; 409 if not PENDING_PAYMENT / expired | SH | no |

### 1.8 Shopper orders — web `orders`(shopper side in `commerce`), App `orders`
| Method + path | Notes | Backend |
| --- | --- | --- |
| GET `/me/orders?tab=…` or `?status=…` | two filter vocabularies (G13) | no |
| GET `/me/orders/summary` | `{toPay,toShip,toReceive,toConfirm}` | no |
| GET `/me/orders/{id}` | detail + timeline + shipment | no |
| POST `/me/orders/{id}/cancel {reason}` · `/confirm-received` | cancel before SHIPPED; confirm records `receivedConfirmedAt`; COMPLETED only by the daily job after the window (G12) | no |
| GET `/me/notifications?page&size` · `/unread-count` · POST `/me/notifications/read` | derived from orders in the mock (G22) | no |

### 1.9 Returns — web `commerce`, App `returns`
| Method + path | Roles | Backend |
| --- | --- | --- |
| GET `/me/orders/{id}/returnable` · POST `/me/returns` (Idem-Key, ≤5 photos) · GET `/me/returns?status=OPEN|DONE` · GET `/me/returns/{id}` · POST `…/cancel` `…/messages` `…/escalate` | SH | no |
| GET `/seller/returns?status=TO_DECIDE|WAITING_GOODS|DISPUTED|DONE` · GET `/seller/returns/{id}` · POST `…/approve` `…/reject` `…/confirm-received` `…/messages` | SO | no |
| GET `/admin/returns?status&q&sellerSlug` · GET `/admin/returns/{id}` · POST `…/decide {outcome:REFUND|RELEASE,note}` `…/messages` | AD, SU write; FI read | no |
| POST `/dev/returns/{id}/expire-deadline` | dev | no |

### 1.10 Seller portal — web `seller`
| Method + path | Roles | Backend |
| --- | --- | --- |
| GET `/seller/onboarding` · PUT `/seller/onboarding/{shop|owner|documents|bank|terms}` · POST `…/submit` (bank holder must equal owner name → 422) · dev `POST /dev/seller/onboarding/approve` | SO | no |
| GET `/seller/dashboard` (money + queue counts + `confirmDeadlines[]`) | SO | no |
| GET/POST `/seller/products` · GET/PUT `/seller/products/{id}` · POST `…/{submit|hide|unhide}` (mock auto-approves review after 5 s) | SO | no |
| GET `/seller/inventory?q&lowStock` · POST `/seller/inventory/{variantId}/adjust {delta,reason}` · GET `…/movements` | SO | no |
| GET `/seller/orders?status=TO_CONFIRM|TO_PACK|READY_TO_SHIP|SHIPPING|DELIVERED|CANCELLED|RETURNS` · GET `/seller/orders/{id}` (money breakdown) · POST `…/{confirm|reject|pack|handover}` | SO | no |
| GET/PUT `/seller/settings` | SO | no |
| **Missing in mock:** seller finance/wallet/settlements/payout (S-09/S-10 in `screens-web.md`) — G14 | SO | no |

### 1.11 Admin marketplace — web `admin-marketplace`
| Method + path | Roles | Backend |
| --- | --- | --- |
| GET `/admin/customers?q&kycTier` · GET `/admin/customers/{id}` | ST | no |
| GET `/admin/sellers?status&q` · GET `/admin/sellers/{id}` · POST `…/{approve|reject|suspend|reinstate}` · PUT `…/commission {ratePercent 0–30}` | read ST; write AD,SU; commission AD,FI | no |
| GET/POST/PUT `/admin/catalog/categories` (tree + `commissionRatePercent`) | AD,SU (FI commission) | no |
| GET `/admin/catalog/moderation?status` · POST `/admin/catalog/products/{id}/{approve|reject}` | AD,SU | no |
| GET `/admin/marketplace-orders?…` · GET `…/{id}` (+`sagaEvents[]`) · POST `…/{id}/cancel` | ST read; AD,SU cancel | no |
| GET `/admin/marketplace-audit` | ST | no |

### 1.13 Uploads (T8b; used by B5 and B10) — contract item 14
| Method + path | Purpose | Roles |
|---|---|---|
| POST `/uploads/presign {purpose, contentType, size, fileName?}` | presigned PUT for one file | signed-in; the purpose decides the role (`PRODUCT_*`, `SHOP_*`, `SELLER_*` = seller owner/staff; `RETURN_PHOTO` = shopper) |
| PUT `<uploadUrl>` (mock: `/_mock/uploads/{uploadId}`) | the bytes, no `Authorization` | anyone holding the signed URL |

No mock exists yet: the FE adds it (web MSW + `tools/mock-server`) in TASK-055, with the same limits table.

### 1.12 Coverage by client
Web and mock-server serve everything above. **App** uses: auth, wallet (balance/tx/top-up/transfer/qr/lookup/contacts/confirm), bank-sim accounts+transfers, catalog (categories/home/products/sellers), cart, checkout, payment-intents, `/me/orders*`, `/me/returns*`, `/me/addresses`, `/dev/…/simulate`. The app does **not** call seller, admin, legacy, `/me/notifications` or `/campaigns` (it has `lib/campaigns.ts`/`notifications.ts` that need checking by mobile-dev; not verified).
