# Verification report

On 13 December 2026, a fresh local Git clone of `95dccfd` passed the backend and frontend suites,
the production build and a live Chrome workflow. The clone had no `.env`, Maven target directory
or installed npm dependencies. Maven and Docker could use their existing machine caches.
The screenshot capture added only `docs/screenshots/` to the clone's Git status.

| Check | Result |
| --- | --- |
| Maven Wrapper 3.9.9, JDK 21.0.4, Spring Boot 4.2.0, JUnit 6.1.3 | 70 passed, 0 failures, 0 errors, 0 skipped |
| Testcontainers 2.0.5 and Flyway 12.11.0 | PostgreSQL 17.11 started and V1 applied successfully to the empty schema |
| Node 24.18.0, npm 11.16.0, Vitest 4.1.12 | Locked install succeeded, 15 tests passed across 3 files |
| TypeScript 6.0.3 and Vite 8.4.2 | Type check and production build passed |
| Live application | Packaged JAR, PostgreSQL, Vite and Chrome passed the workflow below |

## Coverage

| Tool | Lines | Branches | Other counters |
| --- | --- | --- | --- |
| JaCoCo 0.8.16 | 363/368 (98.64%) | 126/140 (90.00%) | 2,290/2,331 instructions, 32/32 classes |
| Vitest V8 | 178/189 (94.17%) | 167/192 (86.97%) | 204/231 statements, 69/79 functions |

Frontend coverage includes all seven production TypeScript files, including the browser entry point.
It excludes test files and the test helper. The browser run contributes no coverage to these figures.
Coverage gaps include the browser bootstrap, some modal and filter interactions and defensive backend branches.

## Assessment checks

| Area | Evidence |
| --- | --- |
| Data integrity and architecture | 25 schema tests, 1 ArchUnit test and 1 health test. PostgreSQL enforces normalized keys, bounded capacity, restrictive foreign keys, booking arithmetic and status consistency. |
| Authentication and access | 9 auth API, 9 access policy, 6 admin seed and 1 signing key test. Includes registration races, role assignment, password limits, claim validation, origin checks and unauthorized requests. |
| Event management | 10 event API tests cover admin writes, authenticated reads, code normalization, capacity, strict numeric input, combined search filters, literal wildcards and inclusive Asia/Kolkata dates. |
| Booking | 8 booking API cases cover ownership, immutable price snapshots, invalid counts, history after deletion and the transaction checks below. |
| SPA | 4 health, 6 customer and 5 admin cases cover routes, authentication, filters, stale inventory, cancellation, empty/error states and admin changes. |
| Test-first history | The event, booking, user and admin test checkpoints are `ccc76ec`, `b4f550f`, `d1ca2b9` and `1185437`. Their implementation checkpoints are `50a75c5`, `de6d0bb`, `5f54cb0` and `95dccfd`. |

### PostgreSQL concurrency and rollback

[BookingApiTest](../backend/src/test/java/com/incubyte/ticketing/BookingApiTest.java) sends independent
HTTP requests from virtual threads, synchronizes competitors at a barrier and checks committed inventory
with SQL. The test asserts that available seats plus confirmed ticket quantities equal total capacity.

| Scenario | Verified result |
| --- | --- |
| 100 simultaneous one-ticket attempts for 10 seats | Exactly 10 HTTP 201 and 90 HTTP 409 responses. 0 seats left and 10 confirmed tickets. |
| Two cancellations of the same two-ticket purchase | One 200 and one 409. All 3 seats available again and 0 confirmed tickets. |
| Delete against purchase of the last seat | The test accepted only a successful booking with deletion blocked, or a successful deletion with `EVENT_NOT_FOUND` and no orphan booking. The report does not record which won. |
| Forced booking insertion failure | The inventory decrement rolled back. 1 seat available and 0 confirmed. |
| Forced seat return failure | Cancellation rolled back. 0 seats available and 1 confirmed. |
| Booking and cancellation blocked until the start instant | Both returned 409 `EVENT_STARTED`. PostgreSQL lock inspection confirmed the wait before the test clock advanced. Neither changed inventory. |

### Browser and accessibility

[The Chrome check](../frontend/e2e/verify.mjs) created four events as an isolated admin, edited one,
added seats and dismissed a phone-width dialog with Escape. A new customer registered, searched by
name and venue, saw a disabled sold-out action and booked two ₹1,200 tickets. The displayed total was
₹2,400. Cancellation restored 38 available seats. A different account saw empty history. The admin
deleted the event and the original customer still saw its cancelled booking.

All seven [screenshots](screenshots/) matched the prior browser run byte for byte. The checks covered
1487 × 1058 and 390 × 844 viewports. Each state passed a horizontal overflow check and axe-core 4.14.1
reported zero violations for the WCAG 2.0 and 2.1 A/AA tags. Automated checks cannot establish full
accessibility or compatibility across browsers.

## Reproduce

With the [prerequisites](../README.md#run-locally) and Chrome installed, keep Docker running and
the three application ports free. From the repository root in PowerShell, run

```powershell
Set-Location backend
.\mvnw.cmd -ntp -B clean verify
Set-Location ../frontend
npm.cmd ci --no-audit --no-fund
npm.cmd test -- --coverage --coverage.include="src/**/*.{ts,tsx}" --coverage.exclude="src/**/*.test.tsx" --coverage.exclude="src/testSupport.tsx" --coverage.reporter=text --coverage.reporter=html --coverage.reporter=json-summary
npm.cmd run build
npm.cmd run test:browser
```

Surefire writes per-suite results to `backend/target/surefire-reports/`. Open
`backend/target/site/jacoco/index.html` and `frontend/coverage/index.html` for line-level reports.
The coverage counters come from `jacoco.xml` and `coverage-summary.json`. This was a local run.
Hosted CI and deployment were outside the verification scope.
