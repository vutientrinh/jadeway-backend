# Backend docs

- **Start here:** [`ROADMAP.md`](ROADMAP.md): every step in order (business B0–B12 and technical T1–T15), where you are now.
- Done so far: [`DONE.md`](DONE.md).
- Plan detail: [`plan/business-stages.md`](plan/business-stages.md), [`technical-roadmap.md`](technical-roadmap.md),
  [`plan/api-inventory.md`](plan/api-inventory.md), [`plan/api-contract.md`](plan/api-contract.md), [`plan/decisions.md`](plan/decisions.md).
- P0 reliability roadmap (Tasks 0–8, some still open: event contracts, operations, more tests, rollout):
  [`kafka-transactional-outbox-roadmap.md`](kafka-transactional-outbox-roadmap.md). Its open tasks are folded into B0, T5, T7 and B12.

## Guides (written before the code)

| Step | Guide | Status |
| --- | --- | --- |
| **A schema switch** | [`schema-switch-guide.md`](schema-switch-guide.md) | **do next**: UUID v7, `TIMESTAMPTZ`, VND money, V5 fixes; makes the tests green again |
| 1a API docs (step C) | [`api-docs-scalar-guide.md`](api-docs-scalar-guide.md) | after auth stage 2 (step B); being corrected per BA TASK-056 |
| T1 auth | [`security-auth-guide.md`](security-auth-guide.md) | in progress: stage 1 committed, stage 2 started; do step A first. Guide being rewritten for UUID, `Instant`, `/api` (BA TASK-056) |
| B1 + T3 | [`redis-otp-rate-limit-guide.md`](redis-otp-rate-limit-guide.md) | ready, after T1 |
| B0b (step E) | not written yet | after auth stages 3–7 |
| T2 | not written yet | after T1 |

## Working rules

- Guides are written before the code. When one is finished, add 3–5 lines to `DONE.md`, tick it here and in `ROADMAP.md`, and delete the guide (git keeps it).
- Fix a guide when the real code turns out different.
- A step starts only when the decisions it needs (`plan/decisions.md`) are made.
