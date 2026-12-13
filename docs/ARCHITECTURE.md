# Event Ticket Booking System architecture

## Module boundaries

The Java 21 and Spring Boot application is a modular monolith backed by PostgreSQL 17.11.
Web adapters handle HTTP, application services own transactions, and persistence adapters use
`JdbcClient` with bound SQL parameters. Flyway manages the schema.

| Module | Responsibility |
| --- | --- |
| Identity | Register and authenticate users, seed the admin account and issue tokens. |
| Event | Maintain event details and capacity, search upcoming events and expose the `EventInventory` interface to booking. |
| Booking | Record purchases, cancellations and personal history. Coordinate inventory changes through `EventInventory` within the booking transaction. |
| Shared | Configure security, the clock, JSON handling and API errors. |

ArchUnit checks for module cycles, prohibits application-to-adapter dependencies and keeps
domain classes independent of Spring, application services and adapters.

## Inventory and transactions

For each event, **available seats + confirmed ticket quantities = total capacity**.
Each write use case runs in one PostgreSQL `READ COMMITTED` transaction. Existing-event writes
lock the event row first. Booking, cancellation, editing and seat addition read the clock after
acquiring that lock so a request that waited past the start instant fails. Instants use PostgreSQL
microsecond precision. Exceptions roll back the transaction before the API translates the error.

| Operation | Writes and checks under the event lock |
| --- | --- |
| Book | Acquire `FOR NO KEY UPDATE`. Decrement availability only if the event is upcoming and enough seats remain. Use `RETURNING ticket_price` to snapshot the unit price and insert the confirmed booking with its total. |
| Cancel | Read the booking to verify ownership, then lock its event. Before the start, change `CONFIRMED` to `CANCELLED` conditionally and return the seats. Only the successful transition can release inventory. |
| Edit | Update event details. Reject changes to availability and attempts to reopen a started event. |
| Add seats | Check the requested increment against remaining capacity before adding it to both total and available seats. |
| Delete | Acquire `FOR UPDATE`. Confirmed tickets block deletion. With only cancelled bookings, set `deleted_at` to preserve history. With no bookings, delete the event and release its code. |

The [Flyway schema](../backend/src/main/resources/db/migration/V1__create_ticketing_schema.sql) defines UUID
keys, unique normalized emails and event codes, and restrictive foreign keys from bookings to users and events.
Database checks enforce seat bounds, valid cancellation status and timestamps, and
`total_price = unit_price × tickets`. Indexes support upcoming-event queries, per-user history
and booking lookup by event. See the [booking total precision decision](DECISIONS.md#booking-total-precision).

## API contract

All paths below start with `/api`. Registration, login and health are public. Protected routes return
401 for an invalid or missing token and 403 for insufficient privileges. Errors use RFC 9457 Problem
Details with an application `code`. Field validation errors include an `errors` map.

| Method and path | Access | Success |
| --- | --- | --- |
| `GET /health` | Public | 200 with service status when healthy |
| `POST /auth/register` | Public | 201 with profile |
| `POST /auth/login` | Public | 200 with `token`, `expiresAt` and `role` |
| `GET /events`, `GET /events/search` | Signed in | 200 with upcoming events |
| `POST /events`, `PUT /events/{id}`, `DELETE /events/{id}` | Admin | 201, 200 and 204 respectively |
| `POST /events/{id}/add-seats` | Admin | 200 with updated event |
| `POST /events/{id}/book` | Signed in | 201 with booking |
| `GET /bookings/me`, `POST /bookings/{id}/cancel` | Owner | 200 with personal history or the cancelled booking |

### Fields and validation

| Field | Rule |
| --- | --- |
| Registration | Name 1–100 characters, valid normalized email up to 254 characters, nonblank password of 8–72 UTF-8 bytes. |
| `eventCode`, `category` | Trim and uppercase both. Event codes use 3–30 ASCII letters, digits or hyphens. Categories accept 1–50 characters. |
| Event `name`, `venue` | Each accepts 1–150 characters after trimming. |
| `startsAt`, `ticketPrice` | Future ISO 8601 timestamp with offset. INR price from 0 to 1,000,000 with at most two decimal places. |
| `seatsAvailable` | On creation, an integer from 0 to 100,000 sets initial capacity. On update, omit it or send the current availability. |
| `seats`, `tickets` | Positive JSON integers. Seat addition is capped at 100,000 total capacity. A purchase must fit available inventory. |

Malformed JSON, invalid UUIDs, fractional or quoted counts and inverted search ranges return 400.
Missing records return 404. Duplicate codes, insufficient seats, closed booking windows, repeated
cancellations and deletion with confirmed bookings return 409.

Search combines `name`, `venue`, `category`, `dateFrom`, `dateTo`, `minPrice` and `maxPrice` with AND.
Text filters match case-insensitive literal substrings, including percent and underscore. Prices are
inclusive. Calendar dates use Asia/Kolkata, from midnight on the first day to midnight after the
last day, exclusive. Results include only upcoming events and are ordered by start time, then ID.

Event responses include details, capacity, availability and `bookable`. Bookings include booking and
event IDs, ticket count, unit and total prices, status, timestamps, an event summary and `cancellable`.

## Authentication and frontend state

Registration assigns `USER` and stores a BCrypt hash. Admin seeding creates an absent account,
preserves an existing admin and fails on an ordinary user's email. Spring Security validates HS256
tokens against the configured issuer, audience, expiry, UUID subject and role. Tokens last one hour.
The signing key requires at least 32 random bytes. The API uses stateless bearer authentication and
allows CORS from the configured frontend origin.

React Router controls access to screens. TanStack Query keeps private data in a per-session cache,
clears it on sign-out or expiry and refreshes affected data after mutations. Filters live in the URL.
The booking dialog computes totals in minor units, caps quantities at available seats and disables
pending submissions. The UI rechecks start times while open. The API enforces inventory, time and
ownership rules independently. See the [test report](TEST-REPORT.md) for transaction, browser and
accessibility checks.
