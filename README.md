# Event Ticket Booking System

Phase 1 provides the application shell, database schema and health check.
The company confirmed by email that any language or framework is permitted, so the backend uses Java 21 and Spring Boot 4.2.0.

## Run locally

Install a JDK 21, Node.js 24 LTS with npm and Docker with Linux containers and Compose.
Set `JAVA_HOME` to the JDK. The backend includes Maven Wrapper 3.9.9.

From the repository root, copy `.env.example` to `.env` **only if it does not exist**.
Set `POSTGRES_PASSWORD` to a unique random alphanumeric value before the first start.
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

## Verify

With Docker running, use `.\mvnw.cmd verify` in `backend/`. Tests start an isolated PostgreSQL container on a dynamic port.
Use `./mvnw` in Unix shells. Surefire results are in `backend/target/surefire-reports/`
and the JaCoCo report is in `backend/target/site/jacoco/index.html`.

In `frontend/`, run `npm ci`, `npm test` and `npm run build` to install the locked dependencies, run Vitest, type-check and build.

See the [architecture](docs/ARCHITECTURE.md) and [decisions](docs/DECISIONS.md) for the agreed scope.
