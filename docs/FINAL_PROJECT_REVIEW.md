# DefectFlow — Final MVP review (university defense)

This document describes the **running MVP**, based on source in this repository. It is written so a student can explain the system, not only click through the UI.

**Sources:** `backend/src/main/resources/schema.sql`, `schema-alter.sql`, Spring controllers/services/entities, `SecurityConfig`, frontend routes and services, `README.md`, `docs/API.md`.

Do not treat a React page as proof that data is stored in PostgreSQL. Persistence is confirmed when a controller, service, repository, entity, and table exist.

---

## 1. Implementation inventory

| Module | UI | Backend | Database | Verdict |
| --- | --- | --- | --- | --- |
| Authentication | Login, register, logout | `AuthController` + Spring Security session/CSRF | HTTP session; `users.password_hash` | **Implemented** |
| Authorization | Role-based UI hiding | `AccessService` + authenticated `/api/**` | Role on `users`; memberships | **Implemented on the API** |
| Projects | Dashboard + project details (`/projects` redirects) | `ProjectController` | `projects` | **Persisted** |
| Membership / invitations | Project details + `/invitations` | `ProjectMembershipController` | `project_memberships` | **Persisted** |
| Bugs | List, details, create, edit, status, assignee | `BugController` | `bugs` | **Persisted** |
| Bug comments | Details | `GET/POST /api/bugs/{code}/comments` | `bug_comments` | **Persisted** |
| Bug history | Details | `GET /api/bugs/{code}/history` | `bug_history` | **Persisted** |
| Bug delete | No | No `DELETE /api/bugs` | — | **Not implemented** |
| Test Cases / Steps | List, details, create, edit, delete, status | `TestCaseController` | `test_cases`, `test_steps` | **Persisted** |
| Test Suites | Yes | `TestSuiteController` | `test_suites`, `test_suite_cases` | **Persisted** |
| Test Runs / results | Yes, including step execution | `TestRunController` | `test_runs`, `test_results`, `test_step_results` | **Persisted** (snapshot on create) |
| Releases | List + details | `ReleaseController` | `releases` | **Persisted** |
| Quality overview / gates | Release details | `GET .../quality`, `GET/PUT .../quality-gate` | `release_quality_gates`; optional `test_runs.release_id` | **Persisted** |
| Users | ADMIN pages | `UserController` | `users` | **Persisted** |
| Dashboard | Cards + project pipeline | `GET /api/dashboard` | Existing tables | **Persisted / role-scoped** |
| Reports | `ReportsPage` | `GET /api/reports/overview` | Existing tables | **Persisted / aggregated** |
| Report export | No | No endpoint | — | **Not implemented** |
| Docker | — | — | — | **Not implemented** |
| Selenium / REST Assured | — | JUnit + MockMvc | — | **Not implemented** |

### Module notes

**Auth.** Passwords are hashed with BCrypt. Login is `POST /api/auth/login` with `{ identifier, password }`. The session cookie is `JSESSIONID`. CSRF uses cookie `XSRF-TOKEN` and header `X-XSRF-TOKEN`. Successful login rotates the session id. `GET /api/auth/me` returns the current user. Self-registration cannot create `ADMIN`. The first ADMIN is created at startup from `APP_ADMIN_*` **only if no ADMIN exists**.

**Projects.** UI routes use public code (`PRJ-1`). `GET /api/projects/{id}` uses the **numeric** primary key. Delete returns **409** if bugs or test cases still reference the project.

**Bugs.** Codes `BUG-n`. Create sets `OPEN` and reporter = session user. `PUT` does not change status. `PATCH .../status` enforces `BugService` transitions. Assigned developers may `FIXED` → `READY_FOR_QA`. Reopen from `CLOSED` requires `reason`.

**Test execution.** Creating a run snapshots suite membership and step text. Cancelled-run results are excluded from pass-rate and quality-gate result metrics.

**Releases.** Version unique per project case-insensitively (`uq_releases_project_version_ci`). Gate `PASSED` is required to mark `RELEASED`.

**Dashboard / Reports.** Role-scoped. Pass rate is `PASS ÷ (PASS + FAIL + BLOCKED + SKIPPED)`, or `null` when nothing was executed. Display percent is rounded; the gate uses the exact actual rate.

---

## 2. Architecture

DefectFlow is a **small layered monolith**: one Spring Boot process, one React app, one PostgreSQL database.

```mermaid
flowchart LR
  subgraph browser [Browser]
    UI[React + TypeScript + Vite]
  end
  subgraph viteDev [Vite dev server :5173]
    Proxy["Proxy /api → :8080"]
  end
  subgraph api [Spring Boot :8080]
    C[Controllers]
    Sec[Spring Security session + CSRF]
    S[Services]
    R[Spring Data JPA repositories]
    E[Entities]
  end
  DB[(PostgreSQL defectflow)]
  UI -->|cookies + JSON| Proxy
  Proxy --> Sec
  Sec --> C
  C --> S
  S --> R
  R --> E
  E --> DB
```

### Frontend

React + TypeScript + Vite (port **5173**) + Axios (`baseURL` `/api`, cookies). Vite proxies `/api` to `http://localhost:8080`.

Routes: login/register (public); dashboard, bugs, test cases/suites/runs, releases, reports, invitations (session); users (ADMIN UI). `/projects` redirects to `/dashboard`.

### Backend

Controller → DTO → service (validation, codes, transitions, `AccessService`) → JPA repository → entity. Packages under `com.defectflow.*`. No microservices.

### PostgreSQL

Database `defectflow` must exist. Startup runs `schema.sql` then `schema-alter.sql`. Hibernate `ddl-auto=validate`.

| Variable | Default |
| --- | --- |
| `DB_URL` | `jdbc:postgresql://localhost:5432/defectflow` |
| `DB_USERNAME` | `postgres` |
| `DB_PASSWORD` | **none — must be set** |

Never commit `backend/.env.local`.

### Public code vs id

| Kind | Example | Used in |
| --- | --- | --- |
| Primary key | `143` | FKs; `/api/projects/143`; `/api/users/67` |
| Public code | `PRJ-1`, `BUG-1001`, `TC-1001`, `TS-n`, `TR-n`, `REL-n` | UI routes; most resource URLs |

---

## 3. Database

Source: `schema.sql` (and additive unique index in `schema-alter.sql`). Tables:

`users`, `projects`, `project_memberships`, `bugs`, `bug_comments`, `bug_history`, `test_cases`, `test_steps`, `test_suites`, `test_suite_cases`, `test_runs`, `test_results`, `test_step_results`, `releases`, `release_quality_gates`.

```mermaid
erDiagram
  users ||--o{ projects : owns
  users ||--o{ project_memberships : member
  projects ||--o{ project_memberships : has
  projects ||--o{ bugs : has
  projects ||--o{ test_cases : has
  projects ||--o{ test_suites : has
  projects ||--o{ releases : has
  bugs ||--o{ bug_comments : has
  bugs ||--o{ bug_history : has
  test_cases ||--o{ test_steps : has
  test_suites ||--o{ test_suite_cases : contains
  test_cases ||--o{ test_suite_cases : in
  test_suites ||--o{ test_runs : executed_as
  releases ||--o{ test_runs : optional
  test_runs ||--o{ test_results : has
  test_results ||--o{ test_step_results : has
  releases ||--|| release_quality_gates : has
```

HTTP sessions are stored by the servlet container (not a custom session table).

---

## 4. REST API

Authenticated session + CSRF. Error body `{ "message": "..." }` (`ApiError`). Full path list: [API.md](API.md).

Common statuses: **200**, **201** (`Location` on many POSTs), **204** (CSRF, logout, some deletes), **400**, **401**, **403**, **404**, **409**.

---

## 5. Tests that exist today

Backend (`backend/src/test`, JUnit 5 + MockMvc / `@SpringBootTest`, live PostgreSQL):

- Auth: `AuthAccessControllerTest`, `AuthSessionControllerTest`
- Users / projects: `UserControllerTest`, `ProjectControllerTest`, `ProjectServiceTest`
- Bugs: `BugControllerTest`, `BugServiceTest`, `BugLifecycleAssignmentTest`
- Test cases / execution: `TestCaseControllerTest`, `TestExecutionControllerTest`
- Dashboard / reports: `DashboardWorkspaceTest`, `ReportOverviewControllerTest`
- Releases / quality: `ReleaseControllerTest`, `ReleaseQualityControllerTest`, `ReleaseQualityGateControllerTest`, `CancelledRunMetricsConsistencyTest`

No REST Assured, Selenium, frontend unit tests, or Testcontainers in `pom.xml`.

```powershell
cd backend
.\mvnw.cmd test
```

```powershell
cd frontend
npm run build
```

---

## 6. Defense checklist

### Environment

1. PostgreSQL running; database `defectflow` exists.
2. Copy `backend/.env.example` to `backend/.env.local` and set `DB_*` (and optional `APP_ADMIN_*`).
3. Backend: `cd backend` then `.\start-backend.ps1` → port **8080**.
4. Frontend: `cd frontend` then `npm install` (once) and `npm run dev` → port **5173**.
5. Open `http://localhost:5173`. Register a user or sign in as the bootstrap ADMIN. This is a real session against PostgreSQL, not a frontend mock.

### UI checks that prove persistence

With backend running, refresh after create:

- Projects, bugs, comments, history, test cases/steps, suites, runs, results, releases, quality gate, reports, invitations.

### Honest limitations (say these in the defense)

- Educational MVP, not a production tracker (no email invites, no report export, no Docker).
- API tests are MockMvc against a real local database, not a separate Selenium suite.
- Project GET-by-id is numeric while the UI prefers public codes.
- Some leftover unused frontend helpers from earlier temporary modules may still exist in the tree; current screens call `/api`.
- CSRF is cookie-based for a same-site SPA (`SameSite=Lax`), not a token stored in `localStorage`.

This review pass did **not** re-run Maven, the frontend build, or a live browser demo. Those were used in earlier implementation phases; a student should still run the checklist above on the demo machine.

---

## 7. How to explain this in an oral exam

1. The browser runs a React SPA.
2. Login obtains a session cookie and a CSRF cookie.
3. Vite forwards `/api` to Spring Boot.
4. Spring Security rejects anonymous `/api` calls (except register/login/csrf).
5. The controller maps JSON DTOs; the service applies codes, membership, and transitions.
6. JPA maps entities to the PostgreSQL tables listed above.
7. Dashboard, reports, and quality gates **aggregate** those tables; they do not keep a second copy of the data.

If asked “is authentication real?”: yes — BCrypt in `users.password_hash`, HTTP session, CSRF, and role/membership checks in services. The UI hiding buttons is not the security boundary.
