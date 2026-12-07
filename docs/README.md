# Backend docs

What is finished: [`DONE.md`](DONE.md). Roadmap with acceptance criteria: [`kafka-transactional-outbox-roadmap.md`](kafka-transactional-outbox-roadmap.md).

## To do, in order

| # | Task | Guide | Status |
| --- | --- | --- | --- |
| 1 | JWT login, refresh tokens, Google sign-in, roles (migration V5) | [`security-auth-guide.md`](security-auth-guide.md) | in progress: Stage 1 verified on a copy (26/26), ready to build |
| 2 | OTP on register / password reset, rate limiting (Redis) | [`redis-otp-rate-limit-guide.md`](redis-otp-rate-limit-guide.md) | after 1 |
| 3 | Operations: metrics, tracing, DLT replay tool, reconciliation attempt counter, alerts, health indicators | roadmap Task 6 (no guide yet) | pending |
| 4 | Event contracts: versioned envelope, schema tests, topic ownership | roadmap Task 3 (no guide yet) | pending |
| 5 | More tests: concurrent payments for one order, rollback, broker down | roadmap Task 7 | pending |
| 6 | Safe rollout and runbooks | roadmap Task 8 | pending |
| 7 | Marketplace / wallet / ledger APIs that the web and app mocks already use | `docs/product/api/`, `docs/product/business-rules.md` | not planned in detail |

## Working rules

- Guides are written before the code. When one is finished, add 3–5 lines to `DONE.md`, tick it here, and delete the guide (git keeps it). The three finished guides (task 4, 5, 7) are already folded into `DONE.md`.
- Keep guides that are not built yet (`security-auth-guide.md`, `redis-otp-rate-limit-guide.md`).
- Fix a guide when the real code turns out different.
