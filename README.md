# Event Ticket Booking System

Phase 2 adds registration, login, optional admin seeding and bearer authentication to the backend.
The company confirmed by email that any language or framework is permitted, so the backend uses Java 21 and Spring Boot 4.2.0.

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
cd backend
.\mvnw.cmd spring-boot:run
```

Flyway applies migrations to PostgreSQL 17.11 on `127.0.0.1:5434` during startup.
Check [API health](http://localhost:8080/api/health) for `{"status":"UP"}`.

In a second terminal from the repository root, run

```powershell
cd frontend
npm ci
npm run dev
```

Open [the frontend](http://localhost:5173). Vite proxies `/api` to port 8080.
Stop each server with Ctrl+C and run `docker compose down` from the root to keep the database volume.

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

## Verify

With Docker running, use `.\mvnw.cmd verify` in `backend/`. Tests start an isolated PostgreSQL container on a dynamic port.
Use `./mvnw` in Unix shells. Surefire results are in `backend/target/surefire-reports/`
and the JaCoCo report is in `backend/target/site/jacoco/index.html`.

In `frontend/`, run `npm ci`, `npm test` and `npm run build` to install the locked dependencies, run Vitest, type-check and build.

See the [architecture](docs/ARCHITECTURE.md) and [decisions](docs/DECISIONS.md) for the agreed scope.
