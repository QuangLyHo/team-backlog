# Team Backlog

A full-stack project/task tracking app (Spring Boot backend + React frontend) built while learning Java, Spring Boot, MySQL, DBeaver, and Docker — supports teams, team-scoped projects, a per-project backlog of tasks, assignees, a status workflow, and JWT auth.

![Team Backlog demo: opening a project, adding and assigning tasks, and updating their status](docs/demo.gif)

## Live

- App: https://team-backlog.vercel.app
- API docs (Swagger UI): https://jira-clone-spring-boot.onrender.com/swagger-ui/index.html

> **Note:** The live demo's backend runs on Render's free tier and sleeps after about 15 minutes of inactivity. The first request can take a minute or two. If the demo is unavailable, you can run the full app locally with Docker Compose using the steps below.

## Stack

**Backend**
- Java 25
- Spring Boot 4.1 (Web, Data JPA, Validation, Actuator)
- Spring Security 7 + JWT (`jjwt`) for stateless authentication/authorization
- MySQL (Aiven in production, Docker locally)
- Docker + Docker Compose (app and MySQL both run containerized)
- Flyway for versioned schema migrations
- Testcontainers for integration tests (spins up a real, disposable MySQL per test run)
- springdoc-openapi for interactive API docs (Swagger UI)
- GitHub Actions for CI
- DBeaver for schema inspection

**Frontend**
- React + Vite
- Plain CSS design system (no UI framework)

**Deployment**
- Backend: Render (Docker-based deploy)
- Database: Aiven (managed MySQL)
- Frontend: Vercel

## Current state

**Domain model**
- `User`, `Team`, `Project`, `Task` entities
- `Team` ↔ `User` many-to-many (`team_members` join table)
- `Project` → `Team` many-to-one (every project belongs to a team)
- `Task` ↔ `User` many-to-many (`task_assignees` join table)
- `Task` → `Project` many-to-one
- `TaskStatus` enum (todo / in_progress / done), `Role` enum (USER / ADMIN)

**API**
- Full CRUD for `/api/tasks`, `/api/users`, `/api/projects`, plus `GET /api/projects/{id}/tasks`
- Teams: `GET`/`POST /api/teams`, `GET`/`POST /api/teams/{id}/members`, and `GET /api/teams/{id}/projects`
- `PATCH /api/tasks/{id}/status` for status-only updates, separate from the full `PUT` update
- Pagination and sorting on the main list endpoints (tasks, projects, a team's projects, users), plus status filtering on `GET /api/tasks`
- Request/response DTOs at the API boundary
- Bean Validation on all inputs, with a global exception handler producing consistent JSON error responses
- Interactive docs at `/swagger-ui/index.html`

**Auth & access control**
- `POST /api/auth/register` / `POST /api/auth/login` — passwords hashed with BCrypt, login issues a signed JWT
- Every other endpoint requires a valid `Authorization: Bearer <token>` header
- A custom `AuthenticationEntryPoint` returns 401 for missing/invalid/expired tokens, keeping 403 reserved for "authenticated but not permitted" — the frontend uses this distinction to redirect to login only on true auth failures
- Authorization rules:
  - Teams: any authenticated user can create a team and becomes its first member; only members can view its member list, add members, or list its projects
  - Projects: only members of a project's team can create, read, update, or delete it, and `GET /api/projects` returns only projects from the caller's teams. Moving a project to another team requires membership in both
  - Tasks: only members of the project's team can create, read, update, or delete its tasks, and `GET /api/tasks` returns only tasks from the caller's teams
  - Task assignees must be members of the project's team
  - Tasks with no project are accessible only to an `ADMIN`
  - Users: only the account owner or an `ADMIN` can update or delete an account, and only an `ADMIN` can call `POST /api/users` (sign-up uses `/api/auth/register`)
- Role changes take effect immediately

**Frontend**
- Login/signup with JWT persisted in `localStorage`
- Team list: create a team, view its members, add members
- Per-team project list with project creation
- Per-project backlog view: create tasks with an assignee picker limited to the project's team, view tasks, change status via a status dropdown
- Automatic logout/redirect on a 401 from any API call

**Data & testing**
- Schema is owned by Flyway migrations (`src/main/resources/db/migration`)
- Hibernate runs with `ddl-auto=validate` — it checks entities against the Flyway-built schema rather than generating it
- 86 automated tests, all self-contained with no manual DB setup:
  - 41 service-layer unit tests
  - 34 `@WebMvcTest` controller-slice tests
  - 11 Testcontainers integration tests that boot the full app against a real MySQL and run the Flyway migrations, including end-to-end checks of the access rules with real JWTs
- GitHub Actions runs the full suite on every pull request to `main` and every push to `main` or `deployment`; Render deploys only after the checks pass

## Running locally

**Backend, with Docker Compose (recommended)**

1. Create a `.env` file in the project root with `MYSQL_ROOT_PASSWORD`, `DB_USERNAME`, `DB_PASSWORD`, and `JWT_SECRET` (generate the last one with `openssl rand -base64 32`).
2. `docker compose up --build`

This builds the app image, starts MySQL, creates a scoped `ticketing_app` DB user via `db-init/init.sql`, and runs Flyway migrations automatically. The API is available at `localhost:8080`.

**Backend, running directly (MySQL still via Docker)**

1. Start a MySQL container (e.g. `docker run` or your existing one) — Flyway will build the schema automatically on first run.
2. Set three environment variables: `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET` (generate the latter with `openssl rand -base64 32`).
3. `./mvnw spring-boot:run`

**Frontend**

1. `cd frontend`
2. Create a `.env` file with `VITE_API_URL` pointing at your backend (e.g. `http://localhost:8080`).
3. `npm install`
4. `npm run dev`

## Running tests

```
JWT_SECRET=$(openssl rand -base64 32) ./mvnw test
```
Requires Docker to be running and a `JWT_SECRET` environment variable, but no local MySQL — the integration test spins up its own MySQL via Testcontainers, and Flyway builds its schema from the same migrations used in step 1 above.

## Roadmap

- Replace the full user list in the "Add member" picker with an invite by email, so `GET /api/users` no longer exposes every account to signed-in users
