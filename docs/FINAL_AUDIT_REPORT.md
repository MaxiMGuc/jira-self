# DefectFlow — Final Audit Report (Phase 1)

Date: 2026-11-05  
Scope: architecture and code audit of the current repository. **No source, schema, configuration, or dependency changes were made.** Maven/npm were not re-run during this audit.

Method: read-only inspection of Spring Boot services/controllers/security, `schema.sql` / `schema-alter.sql`, JPA entities, React pages/services/auth, and documentation. Issues below are included only when the cited code confirms them.

---

## How to read this report

Each finding uses `AUD-xxx`. Priority:

- **CRITICAL** — confirmed security bypass, data loss/corruption, or bypass of a hard business lock.
- **HIGH** — wrong behaviour, inconsistent metrics used for release decisions, security weakness, or documentation that would fail a defense if treated as truth.
- **MEDIUM** — maintainability, performance, misleading UI copy, incomplete error mapping.
- **LOW** — small cleanups.

**Confirmed checks that did *not* become defects** are listed after section H, so they are not mistaken for missing work.

---

## A. Critical Issues

No confirmed CRITICAL defects were found.

In particular, the following were **checked and not confirmed**:

- Public registration cannot create `ADMIN` (`AuthService.register` vs `PUBLIC_ROLES`).
- Role/status self-elevation is blocked in `UserService.changeRole` / `changeStatus`; last active ADMIN is protected.
- `/api/**` requires authentication except register/login/csrf (`SecurityConfig`).
- Controllers return DTOs, not JPA entities; controllers do not inject repositories.
- Bug status cannot be set through `PUT` (only `PATCH .../status` + `ALLOWED_TRANSITIONS` + role checks).
- Release status cannot be set through `PUT` (only `PATCH .../status`); `RELEASED` calls `QualityGateService.requirePassedForRelease`.
- PENDING membership does not grant `canViewProject` (only `ACTIVE`).
- QA/DEVELOPER cannot list the global user catalog (`UserController.findAll` → `requireAdmin`).
- Test-run snapshots copy case/step text; later catalog edits do not rewrite `test_results` / `test_step_results`.
- Duplicate bug-from-FAIL is rejected with HTTP 409.

Remaining security and consistency items are HIGH (session fixation, metric mismatch, developer workflow gap, stale docs), not unauthenticated API access.

---

## B. High Priority

### AUD-001 — Documentation still describes an unauthenticated, frontend-only MVP

| Field | Value |
| --- | --- |
| Category | Documentation / security communication |
| Priority | HIGH |
| Files | `docs/API.md` (line 7); `docs/FINAL_PROJECT_REVIEW.md` (§1 inventory, §4); `README.md` (“What still uses temporary frontend data”); `AGENTS.md`; `docs/PROJECT_CONTEXT.md`; `frontend/README.md` |
| Evidence | `API.md`: “There is no authentication on these endpoints.” `FINAL_PROJECT_REVIEW.md` inventory: Login = “Frontend-only session”; AuthZ = “No Spring Security filter; endpoints are open”; Bug history = “No controller / No bug_history table”; “Not in this schema: bug_history, test_suites, test_runs, releases…”. `README.md` still lists Test Suites, Test Runs, Releases, Reports as temporary frontend data and says those tables do not exist. Live code: `SecurityConfig` session + CSRF; `AuthController` `/api/auth/login`; `BugController.GET /{code}/history`; `schema.sql` tables `bug_history`, `test_suites`, `test_runs`, `releases`, `release_quality_gates`. |
| Why | Defense and onboarding documents contradict the running system. `API.md` even documents role-scoped access a few paragraphs later, so the file disagrees with itself. |
| Impact | A reviewer following the docs will think the API is open, login is `localStorage`, and whole modules are mocks. That is the opposite of the implemented security story. |
| Fix | Rewrite inventory/API/README/AGENTS/PROJECT_CONTEXT against controllers + `schema.sql`. State session cookies, CSRF, and which modules are persisted. Keep `API.md` as a complete endpoint index including `GET /api/bugs/{code}/history`. |

### AUD-002 — Pass rate on one Release page uses two different populations

| Field | Value |
| --- | --- |
| Category | Test management / Quality Gates / Reports consistency |
| Priority | HIGH |
| Files | `ReleaseService.quality` (`countStatusesByReleaseId`); `QualityGateService.evaluate` (`countStatusesByReleaseIdExcludingRunStatus`); `ReportService.overview`; `DashboardService.addExecutionStats` |
| Evidence | Quality Overview: `testResultRepository.countStatusesByReleaseId(release.getId())` — **all** linked runs. Quality Gate: `countStatusesByReleaseIdExcludingRunStatus(..., "CANCELLED")`. Reports: `countStatusesByProjectIdExcludingRunStatus` / `countStatusesByReleaseForProjectExcludingRunStatus`. Dashboard: `countByRunProjectIdAndStatus` with **no** run-status filter. Formula is the same (PASS ÷ PASS+FAIL+BLOCKED+SKIPPED) but the input set is not. |
| Why | The same Release Details screen shows Overview pass rate and Gate pass rate. Cancelled-run results change one number and not the other. Dashboard can show `0` when Reports show `null` (empty executed set). |
| Impact | A project manager can see Overview “failed” while the gate is `PASSED` (cancelled FAILs), or Overview inflated by cancelled PASSes. Release lock uses the gate only, so this is not a bypass of `RELEASED`, but it is a real product inconsistency. |
| Fix | Decide one rule (exclude `CANCELLED` from result stats everywhere, matching the gate/reports spec) and reuse one query helper. Keep cancelled run *counts* visible, but do not mix them into pass rate. Dashboard empty rate should be `null` or documented as `0`. |

### AUD-003 — Assigned developer cannot move FIXED → READY_FOR_QA

| Field | Value |
| --- | --- |
| Category | Bugs / authorization vs lifecycle |
| Priority | HIGH |
| Files | `BugService.requireAllowedTransitionForRole`; `BugService.ALLOWED_TRANSITIONS` |
| Evidence | Transitions allow `FIXED → READY_FOR_QA`. Role check for developers only allows `OPEN→IN_PROGRESS`, `IN_PROGRESS→FIXED`, `REOPENED→IN_PROGRESS` on **assigned** bugs. `FIXED→READY_FOR_QA` is left to admin/owner (`canManageProject`). `PUT` cannot set status, so the UI cannot invent a workaround; the API also rejects the developer. |
| Why | The documented lifecycle expects a developer to finish a fix and hand it to QA. Backend blocks that hand-off for the assignee. |
| Impact | Demo path “developer fixes bug → QA verifies” requires the PM/ADMIN to click READY_FOR_QA. Looks like a product bug in a defense. |
| Fix | Allow the assigned ACTIVE developer `FIXED → READY_FOR_QA` (and keep other developer transitions as they are). Cover with a MockMvc test that PUT still cannot skip the graph. |

### AUD-004 — Custom login does not rotate the HTTP session

| Field | Value |
| --- | --- |
| Category | Authentication |
| Priority | HIGH |
| Files | `AuthService.login`; `SecurityConfig` (no `formLogin` / `sessionFixation().migrateSession()`) |
| Evidence | After `authenticationManager.authenticate`, the code does `httpRequest.getSession(true)` and writes `SPRING_SECURITY_CONTEXT_KEY` into that session. There is no `changeSessionId()` / new session. Spring’s default form-login fixation protection is not used because login is a JSON controller. |
| Why | A pre-login `JSESSIONID` becomes an authenticated session (classic session fixation). SameSite=Lax CSRF cookies reduce cross-site impact on localhost, but the pattern is still wrong. |
| Impact | If an attacker plants a session cookie, login authenticates that session. Educational apps still get asked this in security review. |
| Fix | After successful authenticate, call `httpRequest.changeSessionId()` (Servlet 3.1+) or invalidate and create a new session, then save the security context. Add a test that the cookie value changes across login. |

### AUD-005 — Unique release version is case-insensitive in Java, case-sensitive in PostgreSQL; uniqueness races return 500

| Field | Value |
| --- | --- |
| Category | Data integrity / API errors |
| Priority | HIGH |
| Files | `ReleaseService.requireUniqueVersion`; `schema.sql` `uq_releases_project_version`; `RestExceptionAdvice`; `ReleaseController` |
| Evidence | Service: `existsByProjectIdAndVersionIgnoreCase`. SQL: `UNIQUE (project_id, version)` — PostgreSQL default is case-sensitive, so `1.0` and `1.0` collide, but `v1` and `V1` do not. `RestExceptionAdvice` has no `DataIntegrityViolationException` handler; `ReleaseController` has none either (unlike `BugController` / `TestCaseController` / `ProjectController`). `generateCode()` is exists-then-insert without a lock. |
| Why | Two concurrent creates of the same version, or `v1`/`V1`, either 500 or two rows that the service treats as duplicates. Same TOCTOU exists for `REL-n` / `TR-n` / `BUG-n` / `TC-n` codes. |
| Impact | Demo with two tabs can show a stack-trace 500. Case variants bypass the business unique rule. Unique indexes still protect exact `REL-n` codes (good), but the HTTP mapping is missing for releases. |
| Fix | Normalize version (trim + consistent case) before save; optionally use `UNIQUE (project_id, lower(version))`. Catch `DataIntegrityViolationException` in `RestExceptionAdvice` as 409. Optional: retry code generation on unique violation. |

---

## C. Medium Priority

### AUD-006 — UI copy and leftover temporary stores still describe a mock frontend

| Field | Value |
| --- | --- |
| Category | Frontend |
| Priority | MEDIUM |
| Files | `BugsPage.tsx`, `BugDetailsPage.tsx`, `TestCasesPage.tsx`, `TestCaseDetailsPage.tsx`, `ProjectDetailsPage.tsx`; `frontend/src/services/testCaseService.ts`; `frontend/src/data/temporary*.ts`; `frontend/src/auth/temporaryFrontendAuth.ts`; `frontend/src/auth/sessionStorage.ts`; `frontend/src/services/bugService.ts`; `frontend/src/components/PlaceholderPage.tsx` |
| Evidence | Bugs page: “Test Suites and Test Runs still use temporary frontend data.” Project details: “Releases still use temporary frontend data.” Test case details still calls `getTestCaseById` from the in-memory `testCaseService` when `isTemporaryTestCaseId(id)`. Live list pages use `backendBugService` / `backendTestCaseService`. `temporaryFrontendAuth.ts` / `sessionStorage.ts` are not imported by `AuthContext` (session is `/api/auth/me` + cookies). `PlaceholderPage` is unused (only CSS used by `NotFoundPage`). |
| Why | Remaining mock path is real code, but the default product path is PostgreSQL. Copy and dead modules teach the opposite. |
| Impact | Defense walkthrough reads as if suites/runs/releases are fake. A bookmarked `TEMP-TC-…` URL still hydrates in-memory data. |
| Fix | Delete unused temp auth/stores/services after confirming no imports; remove TEMP-id branch on details; fix page notices. Keep enum option lists (those are not mock data). |

### AUD-007 — List/dashboard queries load more rows than the UI needs

| Field | Value |
| --- | --- |
| Category | Performance |
| Priority | MEDIUM |
| Files | `TestRunRepository.findByProjectIdIn` / `findByReleaseId`; `TestRunService.findVisible`; `DashboardService` (`bugRepository.findAll` / `findByProjectIdIn`, `addExecutionStats`, `recentRuns`) |
| Evidence | Test-run list fetch-joins `run.results` for every run in visible projects. Dashboard admin path loads every bug to count statuses. `addExecutionStats` issues four separate `countByRunProjectIdAndStatus` calls plus suite/run counts. `recentRuns` loads all project runs with results, sorts in memory, then `limit(5)`. Reports already use `GROUP BY` and batched gates — that pattern is the good one. |
| Why | Fine for a lab database; grows with every executed case. Not an N+1 in Reports (AUD scope item 6 is OK there). |
| Impact | Slow list/dashboard as demo data grows; extra memory on `GET /api/test-runs`. |
| Fix | Count queries / DTO projections for lists; `ORDER BY id DESC LIMIT 5` for recent runs; one grouped status query for dashboard execution stats. |

### AUD-008 — `schema.sql` comments and “fresh vs alter” story are out of date

| Field | Value |
| --- | --- |
| Category | Database documentation |
| Priority | MEDIUM |
| Files | `backend/src/main/resources/schema.sql` (header, `test_runs` CREATE, releases comment); `schema-alter.sql`; `application.properties` (`spring.sql.init.schema-locations`) |
| Evidence | Header still says “initial six-table MVP”. Comment: “Test-run association is postponed (add nullable test_runs.release_id later)”. Table 14 comment: “Test runs are not linked in this phase.” The same file then `ALTER TABLE test_runs ADD COLUMN IF NOT EXISTS release_id`. `CREATE TABLE test_runs` still omits `release_id`; the column is added only by ALTER (in `schema.sql` and again in `schema-alter.sql`). `idx_projects_owner_id` exists in alter, not in the original `CREATE TABLE projects`. Startup always runs **both** files (`schema.sql,schema-alter.sql`) with `IF NOT EXISTS` / `ADD COLUMN IF NOT EXISTS` — no `DROP`, so existing data is kept. Hibernate `ddl-auto=validate` after SQL init. |
| Why | Empty PostgreSQL: both scripts run → final shape matches entities (releases, gates, `release_id`). Existing DB: alter is idempotent → data kept. **Only** applying `schema.sql` without the later ALTER block used to be the risk; today `release_id` is inside `schema.sql` as ALTER, so a full file run is enough, but comments still describe Phase-1 postponement. Two files duplicate `CREATE TABLE IF NOT EXISTS` for releases/gates. |
| Impact | Confusion during defense (“which file is source of truth?”). Low risk of structural drift if someone applies an old mental model. |
| Fix | Update comments; optionally add `release_id` to the `CREATE TABLE test_runs` definition for new installs (still keep `ADD COLUMN IF NOT EXISTS` for old DBs). Document that both classpath scripts always run and never drop data. |

### AUD-009 — Inactive or missing user is mapped as 403, not 401

| Field | Value |
| --- | --- |
| Category | Authentication |
| Priority | MEDIUM |
| Files | `CurrentUserService.requireUser`; `RestExceptionAdvice.handleForbidden`; `AppUserDetails` (`isEnabled` = ACTIVE) |
| Evidence | No security context / unknown username / `INACTIVE` all throw `ForbiddenException` → HTTP 403. Login of inactive users is already `DisabledException` → 400 “This account is inactive.” Filter-level anonymous access to `/api/**` is 401 via `HttpStatusEntryPoint`. |
| Why | After deactivation, an existing session gets 403 JSON “This account is inactive” rather than 401, so the SPA may treat it as “forbidden page” instead of forcing re-login (depends on frontend mapping). |
| Impact | Confusing UX; session cookie remains until logout. Not an authorization bypass: `isEnabled` and `requireUser` both refuse INACTIVE. |
| Fix | Throw a dedicated unauthorized exception for missing/inactive session users; invalidate the session on inactive. |

### AUD-010 — Frontend session restore hides non-401 failures

| Field | Value |
| --- | --- |
| Category | Frontend error handling |
| Priority | MEDIUM |
| Files | `frontend/src/auth/AuthContext.tsx` (`restore` `catch`); `frontend/src/services/apiClient.ts` |
| Evidence | `fetchCurrentUser()` errors of any kind set `user` to `null` and `isReady` true. A 500 from `/api/auth/me` looks like “logged out”. |
| Why | The user asked to find API errors hidden behind fallbacks. This is one. |
| Impact | Backend down → login page, not an error banner. |
| Fix | Distinguish 401 from network/5xx; show a connection error without clearing a still-valid cookie blindly. |

### AUD-011 — Exception mapping is split across controllers

| Field | Value |
| --- | --- |
| Category | Maintainability |
| Priority | MEDIUM |
| Files | `RestExceptionAdvice`; `BugController`, `TestCaseController`, `ProjectController`, `UserController` (local `DataIntegrityViolationException`); `ReleaseController`, `TestRunController` (none) |
| Evidence | Global advice handles Forbidden/NotFound/Conflict/IllegalArgument. Unique-code 409 is only on some controllers. Releases/test-runs uniqueness therefore falls through to the container 500 (see AUD-005). |
| Why | Same constraint violation, different HTTP status depending on resource. |
| Impact | Inconsistent API; harder tests. |
| Fix | One `@ExceptionHandler(DataIntegrityViolationException)` in `RestExceptionAdvice` with constraint-name mapping. |

---

## D. Low Priority

### AUD-012 — Session cookie is not `Secure`

| Field | Value |
| --- | --- |
| Category | Configuration |
| Priority | LOW |
| Files | `application.properties` (`server.servlet.session.cookie.http-only=true`, `same-site=lax`; no `secure`); `SecurityConfig` CSRF cookie customizer (path `/`, SameSite Lax, HttpOnly false for SPA read) |
| Evidence | Local app is `http://localhost:5173` → `http://localhost:8080`. `Secure` would break HTTP localhost. CSRF cookie must be readable by JS (`HttpOnly false`) — that is correct for `X-XSRF-TOKEN`. |
| Why | Fine for the university demo. Would matter if the same config were copied to HTTPS production. |
| Impact | Cookie theft on plain HTTP LAN. |
| Fix | Profile-specific `secure=true` when serving HTTPS; do not enable it for local HTTP. |

### AUD-013 — Empty test run can be completed

| Field | Value |
| --- | --- |
| Category | Test runs |
| Priority | LOW |
| Files | `TestRunService` completion (`allMatch` on results being final) |
| Evidence | A suite with zero cases snapshots zero results. `allMatch` on an empty list is true, so `COMPLETED` is allowed. Quality gate `minimumCompletedRuns` can then pass with no tests if a completed empty run is linked. |
| Why | Edge case; still a legal API sequence. |
| Impact | A release could pass a “minimum completed runs = 1” gate with an empty run. |
| Fix | Reject complete when `results.isEmpty()`, or require at least one executed result. |

### AUD-014 — Duplicate / unused frontend pieces

| Field | Value |
| --- | --- |
| Category | Dead code |
| Priority | LOW |
| Files | `PlaceholderPage.tsx`; `temporaryDashboardStats.ts`; `temporaryFrontendAuth.ts`; `temporaryProjectService.ts` |
| Evidence | No page imports `PlaceholderPage`. Dashboard live path is `getDashboard()` → `/api/dashboard`. Auth live path is `authService` + cookies. |
| Fix | Remove in a cleanup PR after grep for imports. |

### AUD-015 — `CurrentUserService` uses 403 for “not authenticated”

Covered with AUD-009. Left here only as a small HTTP-semantics note: prefer 401 for missing authentication.

---

## E. Technical Debt (intentional simplifications)

These are not treated as defects unless they already appear above.

| ID | Item | Evidence | Notes |
| --- | --- | --- | --- |
| TD-001 | No Docker / docker-compose | No Dockerfile/yml in the repo | Listed as future work in README. Not a bug. |
| TD-002 | No Selenium / REST Assured suites | Backend tests are JUnit + Spring MockMvc (as described in `FINAL_PROJECT_REVIEW.md`) | Automation remains a later portfolio piece. |
| TD-003 | No SMTP invitations | Membership is in-app accept/decline | Documented limitation. |
| TD-004 | No `DELETE /api/bugs` | `BugController` has no delete mapping | History-preserving choice. |
| TD-005 | No test-run DELETE | Cancel instead; FKs `ON DELETE RESTRICT` | Correct for snapshots. |
| TD-006 | Code generation is a loop, not a sequence table | `generateCode()` in Bug/TestCase/TestRun/Release/Project/User services | Acceptable for the lab; uniqueness is still constrained in SQL. |
| TD-007 | Role checks are string constants, not a permission engine | `AccessService` | Matches AGENTS.md (“a small role check is enough”). |
| TD-008 | Spring Security is present despite early “don’t add unless asked” in AGENTS.md | `SecurityConfig`, `spring-boot-starter-security` | Already the real auth story; docs should catch up (AUD-001), not remove Security. |
| TD-009 | Reports are aggregations only, not PDF/export | `GET /api/reports/overview` | Scope of Reports Phase 1. |
| TD-010 | `spring.sql.init.mode=always` instead of Flyway | `application.properties` | Idempotent SQL; owner did not ask for Flyway. |
| TD-011 | CSRF cookie readable by JavaScript | `CookieCsrfTokenRepository.withHttpOnlyFalse()` | Required for SPA header pattern. |
| TD-012 | Hibernate `open-in-view` left at default | not set in `application.properties` | Mitigated by fetch-joins on many read paths. |
| TD-013 | Temporary `TEMP-TC-` compatibility branch | `isTemporaryTestCaseId` | Historical leftover; see AUD-006. |

---

## F. Architecture Assessment

### Backend

Small layered monolith is in place and consistent:

- HTTP: `*Controller` → DTO records (`BugResponse`, `TestRunResponse`, `ReleaseResponse`, …).
- Business: `*Service` + `AccessService` / `CurrentUserService`.
- Persistence: Spring Data JPA repositories; entities stay in the service layer.
- Cross-cutting: `RestExceptionAdvice`, BCrypt `PasswordEncoder`, session + CSRF.

No controller → repository usage was found. No Spring bean cycle between `ReleaseService` and `QualityGateService` (`QualityGateService` does not inject `ReleaseService`). Largest classes (`BugService`, `TestRunService`, `ReportService`) are module-sized rather than unrelated god-objects.

Authorization is **not** only `SecurityConfig`: almost every mutating method calls `requireViewProject` / `requireManageProject` / `requireExecuteTests` / `requireManageReleases` / `requireAdmin`. Frontend `ProtectedRoute` / `AdminRoute` hide UI only.

### Frontend

React + TypeScript with route layout, Axios `withCredentials`, CSRF header from `XSRF-TOKEN`, role-aware navigation, and API-backed pages for dashboard, projects, bugs, cases, suites, runs, releases, reports, users. Remaining mock files are leftovers (AUD-006), not the live data path. Forms generally surface 400/403/409 via `read*ApiError` helpers on the API-backed pages.

### Database

PostgreSQL schema is explicit SQL, not Hibernate `update`. FKs are mostly `RESTRICT` (history-preserving). Cascades are limited (test steps with parent case; quality gate with release). Unique codes and `(project_id, version)` exist. Snapshot tables keep copied text **and** `test_case_id` `ON DELETE RESTRICT`, so catalog delete is blocked when execution history exists (`TestCaseService` 409) — history does not silently rewrite, and it also cannot orphan snapshots.

Empty database: create DB `defectflow`, set `DB_PASSWORD`, run backend — `schema.sql` + `schema-alter.sql` create tables. Existing database: scripts are IF NOT EXISTS; rows are not dropped.

---

## G. Recommended Fix Order

1. **Docs for defense (AUD-001)** — cheapest, unblocks honest presentation: README, `FINAL_PROJECT_REVIEW.md` inventory, `API.md` first paragraph + bug history, AGENTS/PROJECT_CONTEXT “temporary tables” sentences, `frontend/README.md`.
2. **Unify pass-rate population (AUD-002)** — one helper excluding `CANCELLED` results; Dashboard + Overview + Gate + Reports.
3. **Developer READY_FOR_QA (AUD-003)** — matches the bug lifecycle you already teach.
4. **Release uniqueness + global 409 (AUD-005, AUD-011)** — normalize version; map unique violations.
5. **Session rotation on login (AUD-004)**.
6. **Remove temp frontend leftovers and stale notices (AUD-006, AUD-014)**.
7. **Dashboard/list query shape (AUD-007)** if demo data is growing.
8. **Schema comments / CREATE vs ALTER clarity (AUD-008)**.
9. **Inactive session 401 (AUD-009, AUD-010)**.
10. **Empty-run complete (AUD-013)** if quality gates are part of the demo script.

Do not start with a rewrite of the layering, a permission engine, or Flyway.

---

## H. Remaining Features / Scope Limitations

Not bugs; not implemented or intentionally out of MVP:

- Docker packaging.
- Selenium E2E and REST Assured as a separate suite.
- Email/SMTP for invitations.
- Bug delete / test-run delete.
- PDF/CSV report export.
- HTTPS / `Secure` cookies for a real deployment.
- Pagination at the SQL layer for large lists (UI paginates in memory on several pages).
- `GET /api/projects/{id}` still uses numeric PK while the UI routes by `PRJ-n` (list-then-match). Awkward, not a security hole if `requireViewProject` holds.

---

## AuthZ matrix (checked against services, not only SecurityConfig)

| Rule | Backend evidence | Result |
| --- | --- | --- |
| Public register cannot create ADMIN | `AuthService.register` rejects `ADMIN` and unknown roles | OK |
| User cannot self-promote | `UserService.changeRole` forbids changing own role; `UserController` is ADMIN-only | OK |
| Last active ADMIN protected | `hasAnotherActiveAdmin` on role and deactivate | OK |
| Passwords hashed | `UserService` + `BCryptPasswordEncoder`; `UserResponse` has no hash | OK |
| Inactive cannot log in | `DisabledException` in `AuthService.login`; `AppUserDetails.isEnabled` | OK |
| QA/DEV no global user list | `GET /api/users` `requireAdmin`; search forbids QA/DEV | OK |
| PM invitee search | `GET /api/users/search` PM → `searchInvitees` QA/DEVELOPER only | OK |
| PM sees owned projects | `AccessService.visibleProjectIds` + `findByOwnerId` | OK |
| QA/DEV only ACTIVE membership | `canViewProject` / `isActiveMember(..., "ACTIVE")` | OK |
| PENDING invitation | invite status `PENDING`; view requires ACTIVE | OK |
| DEV cannot create bugs | `BugService.create` | OK |
| DEV cannot create/execute/complete runs | `requireCreateRuns` / `requireExecuteTests` / `requireCompleteRuns` (QA or admin) | OK |
| DEV cannot manage releases | `requireManageReleases` = admin or owner | OK |
| DEV cannot create bug-from-FAIL | `canCreateBugFromFailure` | OK |
| Frontend Users pages | `AdminRoute` | UI only; backend still required | OK |
| Endpoints with **only** frontend checks | None found for the rules above; hiding buttons is extra | — |

Frontend-only gaps that remain are **copy and dead temp modules**, not missing backend checks for the listed rules.

---

## Module notes (what is actually implemented)

### Bugs

Create/update, assignment (ACTIVE DEVELOPER + ACTIVE membership), comments, history (`GET /{code}/history`), reopen of `CLOSED` with required reason persisted as a comment in the same `@Transactional` method (`BugService`). Status graph is enforced in Java; SQL `CHECK` lists allowed status strings but not the graph (by design). Bypass via `PUT` was not found.

### Test management

Suites require cases in the same project. Step numbers unique and > 0. Run create copies case/step fields (`snapshotCase`). Execution blocked when run is not `IN_PROGRESS`. Overall PASS blocked if a step is FAIL/BLOCKED. FAIL-from-result creates a bug and sets `test_results.bug_id`; second call 409. `createBugFromFailure` and `BugService.create` share a transaction (`@Transactional` on both, `REQUIRED`).

### Releases and quality gates

Default gate on create (`ensureDefault`). `schema-alter.sql` / `schema.sql` `INSERT ... WHERE NOT EXISTS` backfills existing releases. `releasedAt` set once on first `RELEASED`. Linked runs: `ON DELETE RESTRICT`. Unlinked (`release_id` NULL) runs are omitted from quality/gate counts. `PUT` update does not change status. Gate `NOT_EVALUATED` / `FAILED` → 409 on `RELEASED`. **No alternate API was found that sets `RELEASED` without the gate.**

### Reports

`projectCode` required; `requireViewProject` before aggregates. Periods `7d`/`30d` daily UTC, `90d` weekly. Snapshot vs trend separated in the DTO. Cancelled runs excluded from result totals. Gate statuses batched (`findByReleaseIdIn`). No cross-project query without visibility check was found.

### Configuration / secrets (no secret values in this report)

- Root `.gitignore` ignores `.env.local` (any directory). `backend/.gitignore` also lists `.env.local` and `/target/`. `frontend/.gitignore` lists `node_modules`, `dist`, `*.local`.
- `backend/.env.example` has empty `DB_PASSWORD` / `APP_ADMIN_PASSWORD` placeholders only.
- `start-backend.ps1` loads `.env.local` without printing password values (per README and script comments).
- `DB_PASSWORD` has **no** default in `application.properties`.
- No password logging (`System.out` / `log.*password`) found under `backend/src/main/java`.
- CORS: SPA uses Vite proxy `/api` → 8080 (`vite.config.ts`); no extra CORS config required for that setup.
- Docker: not present (TD-001).

---

## Issues explicitly not filed

| Hypothesis | Why it was not filed |
| --- | --- |
| Quality Gate bypass via PUT or entity update | `ReleaseService.update` does not set status; only `changeStatus` does, and it calls `requirePassedForRelease`. |
| Open REST API | `SecurityConfig` `authenticated()` on `/api/**`. |
| Entity leaked on REST | Responses are DTO `from(...)` mappers. |
| Controller using Repository | No `JpaRepository` in `*Controller.java`. |
| Snapshot rewrite when editing a test case | Copied columns; catalog `UPDATE` does not touch `test_results` text. |
| PENDING membership access | `existsByProjectIdAndUserIdAndStatus(..., "ACTIVE")`. |
| Reports mixing snapshot and trend | Separate DTO sections; trends use `created_at` in the window. |
| Reports N+1 | Grouped counts + `findByReleaseIdIn`. |
| Flyway missing | Intentional (`schema.sql` + alter). |
| Enum option lists on the frontend | Configuration, not mock persistence. |

---

## Suggested follow-up (Phase 2 of Final Review)

After the owner accepts this list: fix in the order in section G, then re-audit only the changed modules. Implementation of Java fixes should stay with the project owner unless they explicitly ask the agent to write backend code (`AGENTS.md`).
)
</parameter>