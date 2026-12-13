# Event Ticket Booking System: Architecture Blueprint

## 1. The real problem (root cause)

The client is not asking for CRUD on events. Ticketing fails when **the same seat is sold twice**, when **records disagree with inventory**, or when **the wrong person can change something**. Every decision below protects these invariants.

| # | Invariant | Enforced by |
|---|---|---|
| I1 | Seats available is never negative | Atomic conditional update + DB `CHECK` |
| I2 | `seats_available + SUM(confirmed tickets) = total_seats` | Every change in one transaction; asserted in tests |
| I3 | A booking's price never changes | `unit_price` and `total_price` snapshot |
| I4 | A booking is cancelled at most once | Conditional status transition |
| I5 | No two stored events share a code | Unique index |
| I6 | No booking or cancellation at or after start | Server clock, checked in the write path |

`total_seats` is not requested by the client. It is added because without it I2 cannot be verified.

## 2. Gaps in the requirement, and our decisions

| Question the spec leaves open | Decision |
|---|---|
| Delete an event that has bookings? | Confirmed bookings: 409, so no customer's ticket silently disappears (our choice; the PDF does not say). Only cancelled bookings: soft delete, so history survives. Never booked: hard delete |
| Reuse a deleted event's code? | Stored rows never share a code. A never-booked event is removed, freeing its code; a soft-deleted one keeps it |
| Can `PUT` change seats? | No. A different `seatsAvailable` value gets 400 pointing to `add-seats` |
| Edit an event that already started? | No (409). Otherwise it could be moved to the future and reopened |
| Price changes after booking? | Existing bookings keep their price |
| `tickets`: `1.5`, `"2"`, `0`, `-1`, `null`, huge? | All 400. Disable JSON type coercion, which can otherwise silently accept some of these |
| Can an admin cancel a user's booking? | No. "Only the user who made it" |
| Double click or network retry? | Optional `Idempotency-Key` header returns the original booking |
| Event code case | Trimmed and upper-cased |
| "Protected" event reads | Every event endpoint needs a token |
| Who becomes admin? | Seeded from environment variables. `register` never accepts a role |
| Currency and time | INR, max 2 decimals. Ticket and unit prices use `NUMERIC(12,2)`. Booking totals use at least `NUMERIC(14,2)`. UTC storage, ISO-8601 with offset |
| "Upcoming" | `starts_at > now`; search returns upcoming only |

## 3. Stack

- **Backend:** Java 21, Maven Wrapper 3.9.9, Spring Boot 4.2.0, Spring Security (JWT resource server, HS256), `JdbcClient`, Flyway, PostgreSQL 17.11.
- **Frontend:** React, TypeScript, Vite, Tailwind, React Router, TanStack Query.
- **Tests:** Spring Boot-managed JUnit Jupiter 6, Testcontainers, ArchUnit, JaCoCo, Vitest, React Testing Library.
- **Ops:** Docker Compose, GitHub Actions, OpenAPI UI.

The PDF lists Node, Python or Ruby. The later company email says any language or framework is allowed. The README must state that Java was chosen on the basis of that email.

`JdbcClient` over JPA: correctness here depends on exact SQL. It avoids stale entities overwriting seat counts and avoids a second set of mapping classes.

## 4. Shape: modular monolith, hexagonal

```
backend/src/main/java/.../
  identity/ | event/ | booking/
     domain/        plain Java: entities, value objects, rules (no Spring)
     application/   use cases + port interfaces
     adapter/in/web/         controllers, DTOs
     adapter/out/persistence JdbcClient implementations
  shared/   errors, clock, security, rate limit
```

Dependencies point inward, enforced by an ArchUnit test. Ports exist only where there is a real boundary (repositories, password hashing, token issuing, clock). No interface for its own sake.

The booking use case needs seats, so `booking` calls an `EventInventory` port exposed by `event`. It does not write the events table itself.

## 5. Data model

All fields are required except deletion and cancellation timestamps. Use UUID keys and `timestamptz` for instants. Use PostgreSQL microsecond precision at time boundaries.

- `users(id uuid, email unique lower-case, password_hash, name, role, created_at)` with trimmed email and role `USER` or `ADMIN`
- `events(id uuid, event_code, name, venue, category, starts_at timestamptz, ticket_price numeric(12,2), total_seats, seats_available, deleted_at, created_at, updated_at)`
  - `0 <= seats_available <= total_seats <= 100000`, ticket price from 0 to 1000000
  - unique normalized `event_code`, index on `starts_at`
- `bookings(id uuid, user_id FK, event_id FK, tickets, unit_price, total_price, status, booked_at, cancelled_at)`
  - `unit_price NUMERIC(12,2)`, `total_price NUMERIC(14,2)` or wider with scale 2 (see [precision decision](DECISIONS.md#booking-total-precision))
  - Restrict deletion of referenced users and events. Require 1–100000 tickets, nonnegative prices and `total_price = unit_price * tickets`.
  - Only `CONFIRMED` without a cancellation timestamp or `CANCELLED` with one. Index `(user_id, booked_at DESC)` and `(event_id)`.
  - Only in optional Phase 7, add nullable `idempotency_key` and unique `(user_id, idempotency_key)`.

## 6. Concurrency (the core of the submission)

The application use case owns one PostgreSQL `READ COMMITTED` transaction. Inventory and booking writes share it. Never start an independent transaction for either write. Propagate failures through rollback before translating them to API errors. Keep external calls outside the lock. The initial cancellation ownership lookup is non-locking.

**Rule for every write to an existing event** (book, cancel, update, add seats, delete): in one transaction, lock the event row (`SELECT ... FOR NO KEY UPDATE`; `FOR UPDATE` for delete), **then** read the clock, check the rules and write. A time read before waiting for a lock is stale and could admit a booking after the start.

**Book**, after the lock and clock read:
```sql
UPDATE events SET seats_available = seats_available - :n, updated_at = :now
 WHERE id = :id AND deleted_at IS NULL
   AND starts_at > :now AND seats_available >= :n
RETURNING ticket_price;
```
Then insert the booking with the returned price. The conditions stay in the `UPDATE` as a second guard. Zero rows: report why (404, event started, not enough seats).

**Idempotency (optional, phase 7):** right after the lock, look up `(user, key)`. Same event and count returns the original, even after the start; a different payload returns 422. The lock serialises duplicates for one event. A unique-index violation can then only mean the key was reused across events: roll back the whole transaction and return 422.

**Cancel**, one transaction: find booking (404), check owner (403), lock the event row (`FOR NO KEY UPDATE`), check not started, then `UPDATE bookings SET status='CANCELLED' ... WHERE id=:id AND status='CONFIRMED'` (0 rows: 409), then return the seats. Lock order is always event, then booking.

**Delete**, after locking the row: if `seats_available < total_seats`, confirmed bookings exist (by I2), so 409. Otherwise check, in a new statement, for any booking row: if one exists set `deleted_at`, else delete the row.

**Update** writes only detail columns, never seat columns. **Add seats** increments both seat columns in SQL.

| Alternative | Why not |
|---|---|
| Read, check in Java, save | Oversells |
| Optimistic version + retry | Retry storms on a popular event |
| Conditional update with no prior lock | One round trip fewer, but the start check can use a stale time |
| Redis lock or queue | A second source of truth with no need at this scale |

## 7. API contract

| Endpoint | Success | Errors |
|---|---|---|
| `POST /api/auth/register` | 201 | 400, 409 |
| `POST /api/auth/login` | 200 `{token, expiresAt, role}` | 401 (same message for any cause) |
| `POST /api/events` | 201 | 400, 403, 409 |
| `GET /api/events` | 200 array | 401 |
| `GET /api/events/search?name&venue&category&dateFrom&dateTo&minPrice&maxPrice` | 200 array | 400 (min > max) |
| `PUT /api/events/{id}` | 200 | 400, 403, 404, 409 |
| `DELETE /api/events/{id}` | 204 | 403, 404, 409 |
| `POST /api/events/{id}/book` `{tickets}` | 201 | 400, 404, 409 |
| `POST /api/events/{id}/add-seats` `{seats}` | 200 | 400, 403, 404, 409 |
| `GET /api/bookings/me` | 200 with event summary and `cancellable` | 401 |
| `POST /api/bookings/{id}/cancel` | 200 | 403, 404, 409 |

Errors use RFC 9457 Problem Details plus a stable `code` (`INSUFFICIENT_SEATS`, `EVENT_STARTED`, `DUPLICATE_EVENT_CODE`, `ALREADY_CANCELLED`, `EVENT_HAS_BOOKINGS`). Search filters combine with AND, ranges are inclusive, text is partial and case-insensitive, `%` and `_` are escaped, all values are bound parameters.

### Request fields and limits

| Field | Rule |
|---|---|
| `name`, `email`, `password` (register) | name 1-100; valid email up to 254; password 8-72 bytes |
| `eventCode` | 3-30 of `A-Z 0-9 -` after upper-casing |
| `name`, `venue` (event) | 1-150, not blank |
| `category` | Free text, trimmed and upper-cased, 1–50 characters after normalization |
| `startsAt` | ISO-8601 with offset, in the future |
| `ticketPrice` | 0 to 1000000, at most 2 decimals |
| `seatsAvailable` (create) | integer 0 to 100000; sets `total_seats` too |
| `seats` (add) | integer at least 1; total may not exceed 100000 |
| `tickets` | integer at least 1, not above seats available |

- `PUT` takes all event fields; `seatsAvailable` is optional (see section 2).
- Event responses: `id`, the event fields, `bookable`.
- Booking responses: `id`, `eventId`, `tickets`, `unitPrice`, `totalPrice`, `status`, `bookedAt`, `cancelledAt`.
- 401 without a valid token; 403 for the wrong role or owner.
- Reject missing, null, quoted and fractional counts (including `1.0`) with 400. Check additions against remaining capacity before summing. Malformed JSON, UUIDs and inverted ranges return 400. Inventory conflicts and duplicate normalized event codes return 409.
- Search dates are ISO calendar dates in Asia/Kolkata. Include the end date by comparing against the start of the next local day, exclusively.
- Validation errors list every bad field.

## 8. Security and resilience

- BCrypt with 8–72 UTF-8 bytes. Registration always assigns `USER`. Seed an absent admin only and fail on a conflicting identity without promoting a user.
- Require a random HS256 key of at least 32 bytes from the environment at startup once authentication is enabled. Use the user UUID as subject. Validate algorithm, one-hour expiry, issuer and audience.
- Map role claims explicitly to server authorities. Return consistent 401 and 403 errors.
- CORS limited to the frontend origin. No secrets in Git.
- Optional (phase 7): token bucket rate limit on login and register (per IP) and booking (per user): 429 + `Retry-After`. In-memory, configurable, generous defaults, tested with a fake clock. Several instances would need a shared store.
- Request ID in logs; health endpoint; no passwords or tokens logged.

## 9. Frontend

- Screens: login, register, events (filters kept in the URL), My Bookings, admin.
- Book dialog: cap tickets at seats left and calculate totals in minor units. Disable pending submissions and automatic booking retries. Introduce keys only in Phase 7.
- Scope private queries by user ID and clear them on logout or expiry. Refresh affected listings and bookings after mutations, reconcile conflicts and recheck start times while the page is open.
- Button disabled when sold out or started. The server stays the authority.
- "Only 5 left" badge; loading, empty and error states on every screen.
- Keyboard and screen-reader friendly; works at phone width.
- Token in `sessionStorage`; README names the XSS trade-off against HttpOnly cookies.

## 10. Test strategy (written first)

1. Domain and use cases with a fixed clock, including the exact start instant.
2. Web: validation table and a role matrix (anonymous, user, admin) for every endpoint.
3. Persistence with real PostgreSQL. Force each second write to fail and verify rollback of the preceding inventory decrement or cancellation.
4. **Concurrency:** 100 threads, 10 seats: exactly 10 succeed and I2 holds. Same booking cancelled twice in parallel: one succeeds. Delete racing a booking. A booking that waits on a lock while the clock passes the start must fail. If phase 7 is built: retry with one key gives one booking.
   Coordinate independent transactions with barriers and bounded waits. No sleep-based synchronization or shared test transaction. Check all 90 expected inventory conflicts, every unexpected error and persisted state in a fresh transaction.
5. ArchUnit for dependency direction and domain isolation.
6. Frontend: button states, filters, booking errors, admin visibility.

## 11. Deliberately not built

| Left out | Add it when |
|---|---|
| Microservices, Kafka | Teams or load need independent deployment |
| Redis cache or lock | Multiple instances, or measured read pressure |
| CQRS, event sourcing | Audit and read models outgrow three tables |
| Payments, seat hold with expiry | Money is involved |
| Refresh tokens, pagination | Sessions or event volume grow |
| Waitlist | The client asks |

## 12. Cut order if time runs short

Within 20 working hours, reserve two hours for submission and one hour for contingency. Collect evidence throughout. Add dependencies and abstractions only when needed.

Drop in this order: deployment, rate limiting, idempotency, extra UI polish. Never cut: business rules, required screens, concurrency tests, README with screenshots, test report, AI history.
