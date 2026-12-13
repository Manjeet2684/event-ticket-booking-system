# Design decisions

Codex reviewed the initial design. The findings were subsequently assessed with Claude.

| Decision | Rationale |
| --- | --- |
| Use Java 21, Maven 3.9.9 and Spring Boot 4.2.0 with its managed JUnit 6 version. | The company's follow-up email permitted this stack. Framework-managed versions keep the runtime and tests compatible. |
| Keep inventory and bookings in PostgreSQL with explicit JDBC updates. | A single transaction can change both records, and the inventory update can return the exact unit price charged. |
| Lock the event before checking the time for booking, cancellation, editing or seat addition. | A request can cross the start instant while waiting for a competing transaction. |
| Keep event codes unique across stored rows. | Hard deletion frees a never-booked event's code. Retaining an event for cancelled booking history also reserves its code. |
| Enforce normalized keys, numeric bounds, restrictive foreign keys, price arithmetic and status consistency in the database. | These constraints protect data across write paths. |
| Accept free-text categories and strict integer ticket counts. Use inclusive India-local dates for search and microsecond precision for event instants. | Categories can evolve without a migration. Clients get consistent quantity and time boundaries. |
| Assign new accounts the USER role and seed admins separately. | Seeding an existing email must preserve its identity and role. |
| Isolate frontend query caches by session and disable automatic booking retries. | Account switching must clear private data. Retrying an ambiguous booking can reserve extra seats. |
| Coordinate concurrency tests with barriers and observed lock waits. | HTTP outcomes and committed inventory together expose overselling, double refunds and partial writes. |

## Booking total precision

At the supported maximum, 100,000 tickets at INR 1,000,000.00 total INR 100,000,000,000.00.
The total needs 12 integer digits and two fractional digits. The schema uses `NUMERIC(14,2)`
for booking totals and `NUMERIC(12,2)` for event and unit prices.

## Deferred scope

The 20-working-hour budget prioritized the required workflows and submission evidence.
The review deferred booking idempotency and rate limiting. The proposed idempotency design
uses a unique user/key pair and looks up repeat requests under the event lock. A matching event and
quantity would return the original booking even after the start. A conflicting payload would roll
back and return 422. The proposed rate limits apply per IP to authentication and per user to booking,
with 429 and `Retry-After` when exceeded. OpenAPI UI and request-ID logging were proposed during planning.
