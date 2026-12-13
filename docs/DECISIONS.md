# Design review decisions

Codex reviewed the first design; the findings were then assessed with Claude.

| # | Codex finding | Decision | Reason |
|---|---|---|---|
| 1 | Submission requirements not scheduled | Accepted | Screenshots, "My AI Usage", test report and full AI history are mandatory |
| 2 | Booking could succeed after the start while waiting on a lock | Accepted | Lock the event first, then read the clock |
| 3 | Reusing deleted event codes | Accepted with a change | Codes are unique across stored rows. Never-booked events are removed, so their code is free again |
| 4 | Idempotency recovery needs a clear transaction boundary | Accepted | Look up the key under the event lock; roll back fully on a collision |
| 5 | API contracts incomplete | Accepted | Field limits and response fields added |
| 6 | Update could act on an event that just started | Accepted | Same lock-then-check rule for every event write |
| 7 | Too much scope | Accepted | Rate limiting and idempotency moved to an optional phase |
| 8 | AI attribution must match reality | Accepted | Credit only tools that contributed to each commit |

## Booking total precision

Use `NUMERIC(14,2)` or a wider precision with scale 2 for `bookings.total_price`.
At the agreed limits, 100,000 tickets at INR 1,000,000.00 each total
INR 100,000,000,000.00. That requires 12 digits before the decimal point
and two after it. Keep `events.ticket_price` and `bookings.unit_price`
at `NUMERIC(12,2)`.

## Final review — accepted and frozen

| Phase | Decision | Reason |
|---|---|---|
| 1 | Java 21, Maven 3.9.9, Spring Boot 4.2.0 and its managed JUnit 6 | Keep the platform and test engine aligned |
| 1 | Enforce normalized keys, bounds, restrictive references, price arithmetic and status consistency in PostgreSQL | Protect records across all write paths |
| 3–4 | One READ COMMITTED transaction per write use case, event lock first, rollback before error mapping | Preserve inventory on partial failure |
| 2 | Explicit USER assignment, conflict-safe admin seed, validated JWT claims and role mapping | Prevent unintended privilege changes |
| 3–4 | Flexible categories, strict counts, bounded arithmetic, inclusive India-local calendar dates and microsecond instants | Handle custom categories and boundary values consistently |
| 4 | Coordinate competing transactions and check every outcome, rollback and final inventory | Detect races and unexpected failures reliably |
| 5–6 | Isolate private caches per user and reconcile stale or pending actions | Prevent data leaks and duplicate submissions |
| All | Preserve the 20-hour budget by deferring optional features and collecting evidence continuously | Protect mandatory submission work |
