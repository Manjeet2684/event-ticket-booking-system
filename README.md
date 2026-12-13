# Event Ticket Booking System

**entry** is an event discovery and ticket booking application. Customers can search upcoming events,
book tickets, review their history and cancel before the event starts. Administrators manage event details
and seat inventory. Prices are in INR and the interface displays India Standard Time.

The company confirmed by email that any language or framework is permitted, so the backend uses Java 21 and Spring Boot 4.2.0.

![Upcoming events with remaining seats and a sold-out listing](docs/screenshots/events.png)

[Sign in](docs/screenshots/sign-in.png) · [Phone layout](docs/screenshots/mobile.png) ·
[Booking dialog](docs/screenshots/booking.png) · [My bookings](docs/screenshots/my-bookings.png) ·
[Manage events](docs/screenshots/admin.png) · [Edit on mobile](docs/screenshots/edit-mobile.png)

## Run locally

Install a JDK 21, Node.js 24 LTS with npm and Docker with Linux containers and Compose.
Set `JAVA_HOME` to the JDK. The backend includes Maven Wrapper 3.9.9.

From the repository root, copy `.env.example` to `.env` **only if it does not exist**.
Set `POSTGRES_PASSWORD` to a unique random alphanumeric value before the first start.
Set `JWT_SECRET` to the Base64 encoding of at least 32 cryptographically random bytes.
For a fresh copy of the template, this PowerShell snippet fills only the empty signing key.

```powershell
$path = (Resolve-Path .env).Path
$bytes = [byte[]]::new(48)
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
$settings = [IO.File]::ReadAllText($path)
[IO.File]::WriteAllText($path, ($settings -replace '(?m)^JWT_SECRET=(?=\r?$)', ('JWT_SECRET=' + [Convert]::ToBase64String($bytes))))
Remove-Variable bytes, settings
```

Keep the same credentials while reusing the database volume. Compose reads the root
`.env` and Spring imports it when started from `backend/`. Keep this file private.

```powershell
docker compose up -d --wait
Set-Location backend
.\mvnw.cmd spring-boot:run
```

Flyway applies migrations to PostgreSQL 17.11 on `127.0.0.1:5434` during startup.
Check [API health](http://localhost:8080/api/health) for `{"status":"UP"}`.

In a second terminal from the repository root, run

```powershell
Set-Location frontend
npm.cmd ci
npm.cmd run dev
```

Open [the frontend](http://localhost:5173). Vite proxies `/api` to port 8080.
Stop each server with Ctrl+C and run `docker compose down` from the root to keep the database volume.

The database starts empty. To try both roles, [seed an admin](#optional-local-admin) before registering
customers. Sign in as that admin, choose **Manage events → Create event** and enter a future date and a
positive seat count. Sign out, create an account with a different email, book from **Events** and cancel from **My bookings**.
The automated browser check below exercises both roles without personal credentials.

## Authentication

`POST /api/auth/register` accepts JSON fields `name`, `email` and `password` (8–72 UTF-8 bytes).
The server assigns `USER`. Send `email` and `password` to `POST /api/auth/login` for
`token`, `expiresAt` and `role`. Use `Authorization: Bearer <token>` for protected requests.
Tokens expire after one hour. The default browser origin is `http://localhost:5173`.

### Optional local admin

Leave both admin settings empty for ordinary startup. With the database running and
port 8080 free, run the following in a **new PowerShell terminal** in `backend/`
after `.\mvnw.cmd verify`. Enter the password at the masked prompt, outside shell history.

```powershell
$credential = [PSCredential]::new((Read-Host 'Admin email'), (Read-Host 'Admin password' -AsSecureString))
try {
    $env:ADMIN_EMAIL = $credential.UserName
    $env:ADMIN_PASSWORD = $credential.GetNetworkCredential().Password
    java -jar target/ticketing-0.0.1-SNAPSHOT.jar
} finally {
    Remove-Item Env:ADMIN_EMAIL, Env:ADMIN_PASSWORD -ErrorAction SilentlyContinue
    Remove-Variable credential
}
```

After successful startup, stop with Ctrl+C and close the terminal. The account persists.
Later starts need no admin credentials. Seeding preserves an existing admin's password
and aborts startup if an ordinary user owns the email.

## Architecture

The backend is a modular monolith. Web adapters validate requests, application services own transactions,
and JDBC adapters execute parameterized SQL. Identity issues one-hour HS256 tokens with a UUID subject.
Spring Security validates the signature, expiry, issuer, audience and role. Event management owns seat changes.
Booking uses the event inventory interface inside the same PostgreSQL transaction.

For an existing event, writes lock its row before reading the clock. Under `READ COMMITTED`, the booking
path conditionally decrements available seats and saves the returned unit price and total together.
Only the owner can cancel. A conditional status change returns the seats exactly once. A failure in
either write rolls back the transaction. The invariant is **available seats + confirmed tickets = capacity**.
Confirmed tickets block deletion. Cancelled history keeps the event row hidden from listings and reserves its code.
Events with no bookings can be removed completely.

React Router protects the screens. Each signed-in session gets a separate TanStack Query cache that is
cleared on sign-out or expiry. The bearer token in `sessionStorage` survives a reload within the tab.
An injected script could read it. An HttpOnly cookie would prevent direct token reads and require a
different CSRF strategy. The API enforces authorization independently of the UI.

### Protected API

All paths below start with `/api`. See the [API contract](docs/ARCHITECTURE.md#7-api-contract)
for field limits, response shapes and RFC 9457 errors.

| Route | Access and behavior |
| --- | --- |
| `GET /events`, `GET /events/search` | Signed-in users. Combine `name`, `venue`, `category`, `dateFrom`, `dateTo`, `minPrice` and `maxPrice`. Text matches literal substrings case-insensitively. Dates are inclusive India-local calendar days. |
| `POST /events`, `PUT /events/{id}`, `DELETE /events/{id}` | Admin. Codes are trimmed, uppercased and unique. Supply a future ISO timestamp with an offset. Edits preserve inventory. |
| `POST /events/{id}/add-seats` | Admin. Send `{"seats":5}`. Total capacity is capped at 100,000. |
| `POST /events/{id}/book` | Signed-in users. Send `{"tickets":2}`. Counts must be positive JSON integers. |
| `GET /bookings/me`, `POST /bookings/{id}/cancel` | Owner only. History includes confirmed and cancelled tickets. Booking and cancellation close at the start instant. |

The [design decisions](docs/DECISIONS.md) explain the trade-offs. Optional idempotency and rate limiting
are deferred. The client disables pending actions and automatic retries. After an interrupted booking,
check **My bookings** before submitting again.

## Verify

With Docker running, use `.\mvnw.cmd verify` in `backend/`. Tests start an isolated PostgreSQL container on a dynamic port.
Use `./mvnw` in Unix shells. Surefire results are in `backend/target/surefire-reports/`
and the JaCoCo report is in `backend/target/site/jacoco/index.html`.

In `frontend/`, run `npm ci`, `npm test` and `npm run build` to install locked dependencies, run Vitest,
type-check and build. On Windows, use `npm.cmd` if PowerShell blocks `npm.ps1`.

For the live workflow, install Google Chrome and leave 5434, 8080 and 5173 free. After the Maven build and
`npm ci`, run `npm run test:browser` from `frontend/`. The check starts disposable PostgreSQL, the packaged
API and Vite with generated credentials. It saves screenshots to `backend/target/browser/` and stops the
services it started. Add `-- --capture` to replace the screenshots in `docs/screenshots/`.

The [test report](docs/TEST-REPORT.md) includes coverage commands, race outcomes and browser checks.

## My AI Usage

I used ChatGPT for requirements analysis and architecture planning, Claude to review the design and
Codex for implementation, testing, browser verification and documentation. OpenAI image generation
provided a dashboard design reference. The posters in the application use CSS. The screenshots above
come from the running application.

The most useful review question was what happens when a request waits for a lock until the event starts.
That led to checking the time after acquiring the lock and testing the exact boundary with PostgreSQL.
One early race test also showed a limitation of generated tests. A generic 404 from an absent booking
route could look like a successful deletion race. The test now checks the application error code and
the persisted state. That experience is why I treat a passing status assertion as only part of the evidence.

Original conversation exports or share links belong in [prompts/](prompts/).
