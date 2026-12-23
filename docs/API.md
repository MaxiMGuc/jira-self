# DefectFlow REST API

Base path: `/api`. JSON request and response bodies. Error body is typically `{ "message": "..." }` and may include `"details": [ "..."]` for quality-gate conflicts (`ApiError`).

All `/api/**` routes except the three public auth endpoints require a logged-in session. Unauthenticated calls return **401**. Forbidden role or membership checks return **403** `{ "message": "..." }`. Missing resources often return **404** (sometimes empty body on `ResponseEntity.notFound()`, sometimes `ApiError`). Validation failures return **400**. Unique/FK conflicts return **409**.

There is **no** localStorage token and **no** `Authorization` bearer header. The SPA sends cookies (`withCredentials`).

## Authentication and CSRF

Spring Security session cookies + CSRF.

| Cookie / header | Purpose |
| --- | --- |
| `JSESSIONID` | Session. HttpOnly, SameSite=Lax |
| `XSRF-TOKEN` | CSRF cookie (not HttpOnly) so the SPA can read it |
| `X-XSRF-TOKEN` | CSRF header on POST/PUT/PATCH/DELETE |

Typical SPA flow:

1. `GET /api/auth/csrf` → **204**, sets `XSRF-TOKEN`.
2. `POST /api/auth/register` or `POST /api/auth/login` with `X-XSRF-TOKEN`.
3. Login creates/rotates the HTTP session (`changeSessionId`).
4. `GET /api/auth/me` confirms the session.
5. `POST /api/auth/logout` invalidates the session and deletes `JSESSIONID` (**204**).

Public (permitAll): `/api/auth/csrf`, `/api/auth/register`, `/api/auth/login`. Logout requires an authenticated session.

### `GET /api/auth/csrf`

Ensure a CSRF cookie exists. Body empty. **204**.

### `POST /api/auth/register`

Create a self-service account. Role cannot be `ADMIN`.

Request:

```json
{
  "fullName": "Ada QA",
  "username": "ada.qa",
  "email": "ada.qa@example.com",
  "password": "<password>",
  "confirmPassword": "<password>",
  "role": "QA"
}
```

Allowed `role`: `PROJECT_MANAGER`, `QA`, `DEVELOPER`. **201** `AuthUserResponse`. **409** duplicate username/email. **400** validation.

Registration does **not** log the user in.

### `POST /api/auth/login`

Request: `{ "identifier": "ada.qa", "password": "<password>" }`. `identifier` is username or email.

**200** `AuthUserResponse` plus session cookie. **401** `{ "message": "Invalid username or password." }` or `"This account is inactive."`.

### `GET /api/auth/me`

Current user. **200** `AuthUserResponse`. **401** if not logged in.

`AuthUserResponse` fields: `id`, `code`, `username`, `fullName`, `email`, `role`, `status`.

### `POST /api/auth/logout`

Configured in `SecurityConfig` (not `AuthController`). **204**. CSRF required.

---

## Users and administration

`UserResponse`: `id`, `code`, `username`, `fullName`, `email`, `role`, `status`, `createdAt`, `updatedAt` (never `passwordHash`).

| Method | Path | Purpose | Access |
| --- | --- | --- | --- |
| GET | `/api/users` | List users | `ADMIN` |
| GET | `/api/users/search?q=` | Directory search | `ADMIN` (all); `PROJECT_MANAGER` (invitees) |
| GET | `/api/users/{id}` | Get by numeric id | `ADMIN`, or the same user |
| GET | `/api/users/{id}/memberships` | Memberships of that user | `ADMIN` |
| POST | `/api/users` | Create user (BCrypt, status `ACTIVE`, code `user-n`) | `ADMIN` |
| PATCH | `/api/users/{id}/role` | `{ "role": "QA" }` | `ADMIN` |
| PATCH | `/api/users/{id}/status` | `{ "status": "INACTIVE" }` | `ADMIN` |

`POST /api/users` body: `username`, `fullName`, `email`, `password`, `role`. **201** with `Location: /api/users/{id}`. **409** duplicate username/email/code.

---

## Projects and project membership

Path `{id}` / `{projectId}` is the **numeric** primary key.

`ProjectResponse`: `id`, `code`, `name`, `description`, `status`, `ownerId`, `ownerName`, `createdAt`, `updatedAt`, `activeMemberCount`, `bugCount`, `testCaseCount`.

List/get return only projects the caller may see (`ADMIN`: all; others: owned or active membership).

| Method | Path | Purpose | Access |
| --- | --- | --- | --- |
| GET | `/api/projects` | List visible projects | Authenticated, scoped |
| GET | `/api/projects/{id}` | Get one | Visible project; **404** otherwise |
| POST | `/api/projects` | Create (`PRJ-n` if `code` omitted) | `ADMIN` or `PROJECT_MANAGER` |
| PUT | `/api/projects/{id}` | Update name, description, status, owner | Owner `PROJECT_MANAGER` or `ADMIN` |
| DELETE | `/api/projects/{id}` | Delete | Owner/`ADMIN`; **409** if bugs/test cases remain |

Create body: `code?`, `name`, `description?`, `status?`, `ownerId?` (admin may set owner). Update body: `name`, `description`, `status`, `ownerId?`.

`MembershipResponse`: `id`, `projectId`, `projectCode`, `projectName`, `userId`, `username`, `fullName`, `email`, `role`, `invitedById`, `invitedByName`, `status`, `createdAt`, `respondedAt`.

Membership `status` values include `PENDING`, `ACTIVE`, plus cancelled/declined as stored by the service.

| Method | Path | Purpose | Access |
| --- | --- | --- | --- |
| GET | `/api/projects/{projectId}/members` | List memberships | Visible project |
| POST | `/api/projects/{projectId}/invitations` | Invite `{ "userId": 12 }` | Owner `PROJECT_MANAGER` / `ADMIN` |
| POST | `/api/projects/{projectId}/invitations/{membershipId}/cancel` | Cancel pending invite | Owner / `ADMIN`; **204** |
| DELETE | `/api/projects/{projectId}/members/{userId}` | Remove member | Owner / `ADMIN`; **204** |
| GET | `/api/projects/{projectId}/developers` | Assignable developers | Callers who may assign bugs |

---

## Invitations

There is **no** separate notifications API. Pending invitations are the in-app notification.

| Method | Path | Purpose | Access |
| --- | --- | --- | --- |
| GET | `/api/invitations` | Current user's invitations | Authenticated |
| POST | `/api/invitations/{id}/accept` | Accept | Invitee |
| POST | `/api/invitations/{id}/decline` | Decline | Invitee |

---

## Dashboard

### `GET /api/dashboard`

Optional query: `projectCode` (public code, e.g. `PRJ-1`). **404** if that project is missing or not visible.

Response: `{ "role", "stats", "recentActivity", "recentTestRuns" }`.

- `role` is the caller's role.
- `stats` is a map of counters. Keys depend on role and whether `projectCode` is set. Project-scoped execution stats include `testSuiteCount`, `testRunCount`, `inProgressRunCount`, `completedRunCount`, `cancelledRunCount`, result counts, and `passRatePercent` (`null` when nothing was executed). Cancelled runs are excluded from result metrics.
- `recentActivity[]`: `bugCode`, `eventType`, `fieldName`, `actorName`, `createdAt`.
- `recentTestRuns[]`: `code`, `name`, `status`, `createdAt`.

---

## Bugs and bug history

`{code}` is the public code (`BUG-1001`), not the numeric id.

`BugResponse`: `id`, `code`, `title`, `description`, `projectId`, `projectName`, `projectOwnerId`, `status`, `priority`, `severity`, `assigneeId`, `assigneeName`, `reporterId`, `reporterName`, `environment`, `createdAt`, `updatedAt`.

Visible bugs are those in visible projects.

| Method | Path | Purpose | Access notes |
| --- | --- | --- | --- |
| GET | `/api/bugs` | List visible bugs | Authenticated, scoped |
| GET | `/api/bugs/{code}` | Get one | Visible; **404** |
| POST | `/api/bugs` | Create; status `OPEN`; generate `BUG-n` if `code` omitted | Not `DEVELOPER`. Reporter is the session user (`reporterId` in the body is not used as identity) |
| PUT | `/api/bugs/{code}` | Update title, description, project, assignee, priority, severity, environment | Not status |
| PATCH | `/api/bugs/{code}/status` | One allowed next status | Role-specific (see below) |
| PATCH | `/api/bugs/{code}/assignee` | `{ "assigneeId": 12 }` or `null` to unassign | Who may assign |
| GET | `/api/bugs/{code}/history` | History rows | Visible bug |
| GET | `/api/bugs/{code}/comments` | Comments | Visible bug |
| POST | `/api/bugs/{code}/comments` | Add comment | Author is the session user |
| GET | `/api/bugs/assignees/{projectId}` | Assignable developers | Same as project developers |

Create body: `code?`, `title`, `description?`, `projectId`, `reporterId?` (ignored for identity), `assigneeId?`, `priority`, `severity`, `environment?`.

Priority: `LOW`, `MEDIUM`, `HIGH`, `CRITICAL`. Severity: `LOW`, `MEDIUM`, `HIGH`, `CRITICAL`.

Status body: `{ "status": "IN_PROGRESS", "reason": "optional" }`. `reason` is required when reopening from `CLOSED`.

Comment body: `{ "body": "..." }` (`authorId` may appear in the DTO; the server sets the author from the session). Body max 1000 characters.

History item: `id`, `eventType`, `fieldName`, `oldValue`, `newValue`, `actorId`, `actorName`, `createdAt`.

### Lifecycle

```
OPEN → IN_PROGRESS → FIXED → READY_FOR_QA → VERIFIED → CLOSED
                              READY_FOR_QA → REOPENED → IN_PROGRESS
CLOSED → REOPENED (with reason) → IN_PROGRESS
```

Assigned `DEVELOPER` may also send `FIXED` → `READY_FOR_QA`. Other transitions are limited by role in `BugService`. Invalid transition → **400**.

---

## Test cases and test steps

Path `{id}` is the **public code** (`TC-1001`). Steps have no separate URL; they are nested on the case payload.

| Method | Path | Purpose | Access |
| --- | --- | --- | --- |
| GET | `/api/test-cases` | List visible cases (includes `steps`) | Scoped |
| GET | `/api/test-cases/{id}` | Get by code | Visible |
| POST | `/api/test-cases` | Create; status `DRAFT`; code `TC-n` if omitted | Not `DEVELOPER`; author is session user |
| PUT | `/api/test-cases/{id}` | Update fields and **replace** all steps | Catalog editors |
| PATCH | `/api/test-cases/{id}/status` | `{ "status": "READY" }` | Allowed transitions |
| DELETE | `/api/test-cases/{id}` | Delete | **409** if suite membership or execution history exists |

Create/update writable fields: `code?` (create), `title`, `description?`, `preconditions?`, `expectedResult?`, `priority`, `projectId`, `authorId?` (ignored for identity), `relatedBugId?`, `steps[]`.

Each step: `{ "stepNumber": 1, "action": "...", "expectedResult": "..." }`.

Test-case status: `DRAFT` → `READY` → `ACTIVE` → `ARCHIVED`.

---

## Test suites

`{code}` is `TS-n`. Query `projectCode` optional on list.

`TestSuiteResponse`: `id`, `code`, `name`, `description`, `projectId`, `projectCode`, `projectName`, `createdByName`, `createdAt`, `updatedAt`, plus nested suite cases (`id`, `code`, `title`, `position`).

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/api/test-suites` | List visible (`?projectCode=`) |
| GET | `/api/test-suites/{code}` | Get one |
| POST | `/api/test-suites` | Create |
| PUT | `/api/test-suites/{code}` | Update name, description, membership |
| DELETE | `/api/test-suites/{code}` | **409** if runs exist |

Create: `{ "name", "description?", "projectId", "testCaseIds": [1, 2] }`. Update: `{ "name", "description?", "testCaseIds" }`.

---

## Test runs and test results

`{code}` is `TR-n`. Creating a run copies suite membership and case/step text into `test_results` / `test_step_results`. Later catalog edits do not rewrite those snapshots.

Run status: `IN_PROGRESS`, `COMPLETED`, `CANCELLED`. Result status: `NOT_RUN`, `IN_PROGRESS`, `PASS`, `FAIL`, `BLOCKED`, `SKIPPED`.

`TestRunResponse` includes run fields, optional `releaseCode` / `releaseVersion` / `releaseName`, counts (`totalCount`, `passCount`, `failCount`, `blockedCount`, `skippedCount`, `notRunCount`, `inProgressCount`), and `results` as summaries (no step bodies). Result detail includes `steps`.

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/api/test-runs` | List (`?projectCode=` `&releaseCode=`) |
| GET | `/api/test-runs/{code}` | Run + result summaries |
| POST | `/api/test-runs` | Create from suite; optional release |
| PATCH | `/api/test-runs/{code}/status` | `{ "status": "COMPLETED" }` or `CANCELLED` |
| GET | `/api/test-runs/{code}/results` | Result summaries |
| GET | `/api/test-runs/{code}/results/{resultId}` | Result + steps |
| PATCH | `/api/test-runs/{code}/results/{resultId}` | `{ "status", "actualResult?", "comment?" }` |
| PATCH | `/api/test-runs/{code}/results/{resultId}/steps/{stepId}` | Same fields for one step |
| POST | `/api/test-runs/{code}/results/{resultId}/bug` | Create a bug from a failed/blocked result |

Create: `{ "name", "suiteCode", "releaseCode?" }`. `releaseCode` must be a `PLANNED` or `IN_PROGRESS` release in the same project as the suite.

Bug-from-result: `{ "title", "description?", "priority", "severity", "environment?" }` → `BugResponse`.

Execution is intended for `QA` (and `ADMIN` / owning `PROJECT_MANAGER` as implemented in the service). Developers cannot create runs.

---

## Releases

`{code}` is `REL-n`. List query `?projectCode=`.

`ReleaseResponse`: `id`, `code`, `version`, `name`, `description`, `status`, `targetDate`, `releasedAt`, `projectId`, `projectCode`, `projectName`, `projectOwnerId`, `createdByName`, `createdAt`, `updatedAt`.

Status: `PLANNED` → `IN_PROGRESS` → `RELEASED`, or `CANCELLED` from planned/in progress. `releasedAt` is set on `RELEASED`. Version is unique per project **case-insensitively**. Duplicate version → **409** `"A release with this version already exists in the project."`

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/api/releases` | List visible |
| GET | `/api/releases/{code}` | Get one |
| POST | `/api/releases` | Create |
| PUT | `/api/releases/{code}` | Update version, name, description, targetDate |
| PATCH | `/api/releases/{code}/status` | `{ "status": "IN_PROGRESS" }` |

Create: `{ "version", "name", "description?", "projectId", "targetDate?" }`.

`PATCH` to `RELEASED` requires quality gate status `PASSED`. `FAILED` or `NOT_EVALUATED` → **409** with `message` and `details` (failed criteria).

---

## Quality overview and quality gates

Pass rate: `PASS ÷ (PASS + FAIL + BLOCKED + SKIPPED)`. `null` / no executed tests when the denominator is 0. Results that belong to **CANCELLED** runs are excluded everywhere.

### `GET /api/releases/{code}/quality`

```json
{
  "releaseCode": "REL-1",
  "runs": { "totalRuns": 0, "inProgressRuns": 0, "completedRuns": 0, "cancelledRuns": 0 },
  "results": { "totalResults": 0, "passed": 0, "failed": 0, "blocked": 0, "skipped": 0, "notRun": 0, "inProgress": 0 },
  "metrics": { "passRatePercent": null, "totalExecuted": 0, "remainingTests": 0 }
}
```

`passRatePercent` is a rounded percentage for display. The gate compares the **exact** actual pass rate to the threshold.

### `GET /api/releases/{code}/quality-gate`

Returns `{ "releaseCode", "settings", "evaluation" }`.

`settings`: `minimumPassRatePercent`, `maximumFailed`, `maximumBlocked`, `maximumNotRun`, `maximumInProgressRuns`, `minimumCompletedRuns`.

`evaluation`: `status` (`PASSED` / `FAILED` / `NOT_EVALUATED`), `reason`, `actualPassRate`, `displayedPassRatePercent`, counters, `cancelledRuns`, `criteria[]` (`code`, `name`, `actualValue`, `expectedValue`, `result`).

### `PUT /api/releases/{code}/quality-gate`

Same numeric settings as `UpdateQualityGateRequest`. Recalculates evaluation. Owner `PROJECT_MANAGER` / `ADMIN`.

---

## Reports

### `GET /api/reports/overview`

Query: `projectCode?`, `period?` (`7d`, `30d`, `90d`; default `30d`). Invalid period → **400**.

If `projectCode` is omitted, the service picks a visible project.

`ProjectReportResponse`: `project` (`code`, `name`, `status`), `generatedAt`, `period` (`code`, `from`, `to`, `bucket`), `summary` (totals), `bugs` (counts + `byStatus` / `byPriority` / `bySeverity`), `testing` (run/result stats + metrics, cancelled runs excluded from result metrics), `releases` (`byStatus`, `byQualityGate`, `items[]` with `qualityGateStatus` and `passRatePercent`), `trends` (`bugsCreated`, `testRunsCreated` as `{ "date", "count" }`).

There is no export endpoint.

---

## Frontend routes (SPA)

Protected (session required): `/dashboard`, `/dashboard/projects/:id`, `/bugs`, `/bugs/:id`, `/test-cases`, `/test-cases/:id`, `/test-suites`, `/test-suites/:id`, `/test-runs`, `/test-runs/:id`, `/test-runs/:id/results/:resultId`, `/releases`, `/releases/:id`, `/reports`, `/invitations`. `/users` and `/users/:id` are ADMIN-only in the UI. `/projects` redirects to `/dashboard`. Public: `/login`, `/register`.
