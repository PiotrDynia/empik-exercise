# Product Catalog

A product catalog for an online shop (recruitment exercise): Spring Boot backend, React frontend, PostgreSQL.
The UI is in Polish. The plan and the decisions behind it are in [docs/PLAN.md](docs/PLAN.md).

## Run it

Requirements: Docker with Compose v2.

```bash
docker compose up --build
```

Then open **http://localhost:8080**.

| Service | URL |
|---|---|
| App (nginx: frontend + `/api` proxy) | http://localhost:8080 |
| Backend (direct) | http://localhost:8081/actuator/health |
| PostgreSQL | `localhost:5432`, database/user/password `catalog` |

If port 5432 is taken by a local Postgres: `POSTGRES_PORT=5433 docker compose up --build`.

Stop with `docker compose down`; add `-v` to also delete the database volume.

## Development

Requirements: Java 21, Node 22 (see `frontend/.nvmrc`). Maven isn't needed (the project uses the `./mvnw` wrapper).

```bash
# Backend: http://localhost:8081
cd backend && ./mvnw spring-boot:run

# Frontend: http://localhost:5173, proxies /api to localhost:8081
cd frontend && npm ci && npm run dev
```

## Tests

```bash
cd backend && ./mvnw test        # unit tests only
cd backend && ./mvnw verify      # + integration tests (*IT), need a running Docker (Testcontainers)
cd frontend && npm test          # also: npm run lint, npm run typecheck
```
