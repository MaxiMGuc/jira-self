# DefectFlow — Database Entities and Relationships Design

**Status:** historical design proposal. The **current** schema is larger
than the original six-table MVP (memberships, bug history, suites, runs,
releases, quality gates). For the running inventory see
[FINAL_PROJECT_REVIEW.md](FINAL_PROJECT_REVIEW.md) and
`backend/src/main/resources/schema.sql`.

This document records the educational design discussion. Do not use it
as the setup or API guide.

**Sources:** `frontend/src/types/`, `frontend/src/services/`, `frontend/src/data/`, `frontend/src/utils/`, `frontend/src/pages/`, `docs/PROJECT_CONTEXT.md`, `AGENTS.md`.

## Selected stack

- Java 25
- Spring Boot
- Spring Web
- Spring Data JPA
- Hibernate
- PostgreSQL
- Maven

The backend must stay a small university/pet project, not a production enterprise system.

---

## Implemented MVP versus postponed tables

### Initial six-table MVP (created in `schema.sql`)

1. `users`
2. `projects`
3. `bugs`
4. `bug_comments`
5. `test_cases`
6. `test_steps`

Approved MVP rules:

- `BIGINT GENERATED ALWAYS AS IDENTITY` primary keys;
- unique readable `code` on users, projects, bugs, and test cases;
- case-insensitive unique username and email;
- `bugs.assignee_id` may be NULL;
- comments CASCADE with the bug;
- steps CASCADE with the test case;
- `test_cases.related_bug_id` SET NULL if the bug is deleted;
- RESTRICT on project and user FKs that would leave invalid work;
- no demo rows and no plaintext passwords.

### Postponed tables (not in the initial schema)

These remain design notes for later. Matching frontend modules keep using in-memory stores until then:

- `bug_history`
- `test_suites`
- `test_suite_cases`
- `test_runs` (project via `test_suite_id` → `test_suites.project_id`; no `project_id` on the run)
- `test_run_results`
- `releases` (`release_date` may be NULL when this table is added)

Do not create these tables in the first backend version.

---

## 1. Summary of the proposed database

The frontend currently keeps data in isolated in-memory stores. Dashboard numbers are hardcoded sample stats, not aggregates.

The **full long-term design** still maps the current modules onto twelve tables. Only the six MVP tables are created now.

Full list for later (MVP tables first):

`users`, `projects`, `bugs`, `bug_comments`, `test_cases`, `test_steps`, then postponed `bug_history`, `test_suites`, `test_suite_cases`, `test_runs`, `test_run_results`, `releases`.

No extra tables for:

- Dashboard / Reports — these are `COUNT` queries;
- `Person` — merge into `users` (the bug assignee catalog and the Users module currently use different IDs);
- `SessionUser` and demo password `Demo123!` — must not be stored;
- user-to-project membership — user details shows a placeholder only;
- `releaseId` on bugs or test runs — release details count by `projectId` and state that the link does not exist yet.

Recommended primary keys: `BIGINT` identity. Readable identifiers such as `BUG-1001` and `TC-1001` live in a unique `code` column. REST may return `code` so routes like `/bugs/BUG-1001` can stay.

PostgreSQL table names are `snake_case`. Java class names: `User`, `Project`, `Bug`, `BugComment`, `BugHistory`, `TestCase`, `TestStep`, `TestSuite`, `TestRun`, `TestRunResult`, `Release`. Junction: `test_suite_cases` (no dedicated domain module).

---

## 2. Entity list with purpose and important fields

Do not create a table for every frontend type. Nested arrays that are 1:N or N:N still need child or junction tables.

| Table / class | Purpose | Own table? | Identity | Important fields | Foreign keys | Scope |
| --- | --- | --- | --- | --- | --- | --- |
| `users` / `User` | Login and every person reference in the app | Yes | `id` PK; UNIQUE `code`; unique lower(username/email) | `full_name`, `password_hash`, `role`, `status`, `created_at`, `updated_at` | — | **MVP** |
| `projects` / `Project` | Workspace that owns work items | Yes | `id`; UNIQUE `code` | `name`, `description`, `status`, timestamps | — | **MVP** |
| `bugs` / `Bug` | Defect | Yes | `id`; UNIQUE `code` (`BUG-1001`) | `title`, `description`, `status`, `priority`, `severity`, `environment`, timestamps | `project_id`, optional `assignee_id`, `reporter_id` | **MVP** |
| `bug_comments` / `BugComment` | Comments on a bug | Yes: 1:N list with author and time | `id` | `body`, `created_at` | `bug_id`, `author_id` | **MVP** |
| `test_cases` / `TestCase` | Manual test definition | Yes | `id`; UNIQUE `code` (`TC-1001`) | `title`, `description`, `preconditions`, `expected_result`, `priority`, `status`, timestamps | `project_id`, `author_id`, optional `related_bug_id` | **MVP** |
| `test_steps` / `TestStep` | Ordered steps of one case | Yes, **child** table, not a module | `id`; UNIQUE `(test_case_id, step_number)` | `step_number`, `action`, `expected_result` | `test_case_id` | **MVP** |
| `bug_history` / `BugHistory` | Append-only event log | Yes: filtered by bug | `id` | `event_type`, `message`, `created_at` | `bug_id`, optional `actor_id` | **Postponed** |
| `test_suites` / `TestSuite` | Named set of cases in a project | Yes | `id`; UNIQUE `code` (`TS-1001`) | `name`, `description`, timestamps | `project_id` | **Postponed** |
| `test_suite_cases` | Suite membership | Yes: many-to-many, not `testCaseIds[]` | PK `(suite_id, test_case_id)` | `position` | both FKs | **Postponed** |
| `test_runs` / `TestRun` | One execution of a suite | Yes | `id`; UNIQUE `code` (`TR-1001`) | `name`, `status`, `started_at`, `completed_at` | `test_suite_id` only (no `project_id`) | **Postponed** |
| `test_run_results` / `TestRunResult` | Snapshot of a case in a run plus status | Yes; replaces both `testCaseIds` and `results[]` | `id`; UNIQUE `(test_run_id, test_case_id)` | `status`, `comment` | `test_run_id`, `test_case_id` | **Postponed** |
| `releases` / `Release` | Simple project version | Yes | `id`; UNIQUE `code` (`REL-1001`) | `name`, `description`, `status`, nullable `release_date`, timestamps | `project_id` | **Postponed** |

Not entities:

- `Person` — second user list in `temporaryPeople.ts`;
- dashboard DTO — `TEMPORARY_DASHBOARD_STATS`;
- Reports page — placeholder;
- `project_members`;
- session/token tables;
- lifecycle *actions* (`START_PROGRESS`, `MARK_RELEASED`, …) — store the resulting **status**.

`password_hash` exists only on `users`. The Users UI has no password field. REST must never return the hash. Do not persist `authorName` / `actorName`; join `users.full_name`.

Frontend ID patterns: API test cases use `TC-1001`. Temporary suite/run records use `TEMP-TC-1001` so they cannot collide with PostgreSQL codes. Other temporary keys include `TS-1001`, `TR-1001`, `REL-1001`, `user-1001`. Those strings are display keys generated in stores, not database sequences.

---

## 3. Relationships and cardinalities

Verified against the frontend. A junction table exists only where the UI has a many-to-many membership list.

| Entities | Cardinality | FK owner | Mandatory? | Junction? | Why |
| --- | --- | --- | --- | --- | --- |
| User → Bug (reporter) | one-to-many | `bugs.reporter_id` | Yes | No | Create writes `reporterId` |
| User → Bug (assignee) | one-to-many | `bugs.assignee_id` | Yes in current UI (`Bug.assigneeId: string`) | No | One assignee; one user may have many bugs |
| Project → Bug | one-to-many | `bugs.project_id` | Yes | No | Every bug belongs to a project |
| Bug → Comment | one-to-many | `bug_comments.bug_id` | Comment always has a bug | No | Separate array in the bug store |
| User → Comment | one-to-many | `bug_comments.author_id` | Yes | No | `authorId` |
| Bug → History | one-to-many | `bug_history.bug_id` | History always has a bug | No | Separate history array |
| User → History (actor) | one-to-many | `bug_history.actor_id` | Optional (nullable) | No | Frontend only stores `actorName` |
| Project → TestCase | one-to-many | `test_cases.project_id` | Yes | No | |
| User → TestCase (author) | one-to-many | `test_cases.author_id` | Yes | No | |
| Bug → TestCase (related) | one-to-many | `test_cases.related_bug_id` | **Optional** | No | `relatedBugId: string \| null` |
| TestCase → TestStep | one-to-many | `test_steps.test_case_id` | Steps belong to a case | No | Nested `steps[]` |
| Suite ↔ TestCase | many-to-many | junction | Membership optional | **Yes** `test_suite_cases` | `testCaseIds[]` and `listTestSuitesForTestCase` |
| Project → Suite | one-to-many | `test_suites.project_id` | Yes | No | Suite service keeps case and suite in the same project |
| Suite → TestRun | one-to-many | `test_runs.test_suite_id` | Yes (suite-first create) | No | Empty suite cannot start a run |
| Project → TestRun | (postponed) derived | via `test_suites.project_id` | Yes when added | No | Do not store `project_id` on `test_runs` |
| TestRun → Result | one-to-many | `test_run_results.test_run_id` | Result always in a run | No | Snapshot at create |
| TestCase → Result | one-to-many | `test_run_results.test_case_id` | Yes | No | One case can appear in many runs |
| Project → Release | one-to-many | `releases.project_id` | Yes | No | |
| Release ↔ Bug / Run | — | — | — | **No** | Release details count by project and say `releaseId` is not connected |
| User ↔ Project membership | — | — | — | **No** | Placeholder “Projects / Assignments” |

There are no one-to-one relationships.

When a run is created, copy the suite’s current case IDs into `test_run_results`. Later suite edits must not rewrite old runs. That matches `createTemporaryTestRun`.

---

## 4. Primary keys, foreign keys and constraints

### Primary keys

Every table: `id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY`.

Junction `test_suite_cases`: composite PK `(suite_id, test_case_id)`.

This is the usual Spring Data JPA mapping (`Long id`).

### Display identifiers

Unique `code` on `users`, `projects`, `bugs`, `test_cases`, `test_suites`, `test_runs`, `releases`.

Generate `code` in Java services (prefix + counter), not with a database trigger.

Frontend implication: later map API `code` (or both `id` and `code`) instead of inventing IDs in the browser. Until the API exists, the frontend does not need to change.

### Unique values

- `users.username` and `users.email` (prefer unique indexes on `LOWER(...)`);
- `(test_run_id, test_case_id)` — one result per case in a run;
- `(test_case_id, step_number)` — no two steps with the same number;
- `code` on the entities listed above.

### Mandatory and optional fields

Almost all business fields are NOT NULL. Empty UI text can be stored as `''`.

Nullable: `related_bug_id`, `started_at`, `completed_at`, `actor_id`.

`release_date` may be NULL when the postponed `releases` table is added (planned release without a confirmed date).

`assignee_id` is optional in the MVP (`NULL` = unassigned). `reporter_id` remains NOT NULL.

### Status and priority values (CHECK, not workflow)

Allowed strings from frontend const arrays:

| Field | Values |
| --- | --- |
| `users.role` | `ADMIN`, `PROJECT_MANAGER`, `QA`, `DEVELOPER` |
| `users.status` | `ACTIVE`, `INACTIVE` |
| `projects.status` | `ACTIVE`, `ON_HOLD`, `ARCHIVED` |
| `bugs.status` | `OPEN`, `IN_PROGRESS`, `FIXED`, `READY_FOR_QA`, `REOPENED`, `VERIFIED`, `CLOSED` |
| `bugs.priority` | `LOW`, `MEDIUM`, `HIGH`, `CRITICAL` |
| `bugs.severity` | `MINOR`, `MAJOR`, `CRITICAL`, `BLOCKER` |
| `test_cases.status` | `DRAFT`, `READY`, `ACTIVE`, `ARCHIVED` |
| `test_cases.priority` | `LOW`, `MEDIUM`, `HIGH`, `CRITICAL` |
| `test_runs.status` | `NOT_STARTED`, `IN_PROGRESS`, `COMPLETED` |
| `test_run_results.status` | `PASSED`, `FAILED`, `BLOCKED`, `NOT_RUN` |
| `releases.status` | `PLANNED`, `IN_PROGRESS`, `RELEASED`, `CANCELLED` |
| `bug_history.event_type` | `CREATED`, `ASSIGNEE_CHANGED`, `PRIORITY_CHANGED`, `STATUS_CHANGED`, `COMMENT_ADDED` |

CHECK constraints stop illegal strings. They do **not** encode transitions (`OPEN` → only `IN_PROGRESS`, complete a run only when no `NOT_RUN`, and so on). Those rules stay in Java services, as on the frontend.

Create defaults in services, matching the stores: bug `OPEN`, test case `DRAFT`, release `PLANNED`, run `NOT_STARTED`, result `NOT_RUN`, user `ACTIVE`.

### Foreign keys and deletion

| From | Column | To | On delete |
| --- | --- | --- | --- |
| `bugs` | `project_id` | `projects.id` | `RESTRICT` |
| `bugs` | `assignee_id` | `users.id` | `RESTRICT` |
| `bugs` | `reporter_id` | `users.id` | `RESTRICT` |
| `bug_comments` | `bug_id` | `bugs.id` | `CASCADE` |
| `bug_comments` | `author_id` | `users.id` | `RESTRICT` |
| `bug_history` | `bug_id` | `bugs.id` | `CASCADE` |
| `bug_history` | `actor_id` | `users.id` | `SET NULL` |
| `test_cases` | `project_id` | `projects.id` | `RESTRICT` |
| `test_cases` | `author_id` | `users.id` | `RESTRICT` |
| `test_cases` | `related_bug_id` | `bugs.id` | `SET NULL` |
| `test_steps` | `test_case_id` | `test_cases.id` | `CASCADE` |
| `test_suites` | `project_id` | `projects.id` | `RESTRICT` |
| `test_suite_cases` | `suite_id` | `test_suites.id` | `CASCADE` |
| `test_suite_cases` | `test_case_id` | `test_cases.id` | `CASCADE` |
| `test_runs` (postponed) | `test_suite_id` | `test_suites.id` | `RESTRICT` |
| `test_run_results` | `test_run_id` | `test_runs.id` | `CASCADE` |
| `test_run_results` | `test_case_id` | `test_cases.id` | `RESTRICT` |
| `releases` | `project_id` | `projects.id` | `RESTRICT` |

CASCADE for comments/history matches `deleteTemporaryBug`.

RESTRICT on project/suite/case is stricter than the in-memory stores (which can leave orphan string IDs). That is intentional.

Suite and case must share `project_id` — enforce in the service, not with a trigger.

Duplicate suite membership: unique `(suite_id, test_case_id)`.

Duplicate results in a run: unique `(test_run_id, test_case_id)`.

MVP indexes: `bugs(project_id)`, `bugs(status)`, `bugs(assignee_id)`, `test_cases(project_id)`, `bug_comments(bug_id)`. Unique `code` already creates indexes. Postponed tables will add indexes when they are created.

### Security fields

Minimum for Spring Security / form login: `username`, `email`, `password_hash`, `role`, `status`. Inactive users must not authenticate. Do not seed plaintext demo passwords. Prefer deactivating users over deleting them.

---

## 5. Recommended ER diagram

### Initial six-table MVP (matches `schema.sql`)

```mermaid
erDiagram
    users ||--o{ bugs : reports
    users ||--o{ bugs : assigned_to
    users ||--o{ bug_comments : writes
    users ||--o{ test_cases : authors
    projects ||--o{ bugs : contains
    projects ||--o{ test_cases : contains
    bugs ||--o{ bug_comments : has
    bugs |o--o{ test_cases : related_optional
    test_cases ||--o{ test_steps : has

    users {
        bigint id PK
        varchar code UK
        varchar username
        varchar full_name
        varchar email
        varchar password_hash
        varchar role
        varchar status
    }
    projects {
        bigint id PK
        varchar code UK
        varchar name
        varchar status
    }
    bugs {
        bigint id PK
        varchar code UK
        varchar title
        bigint project_id FK
        varchar status
        bigint assignee_id FK
        bigint reporter_id FK
    }
    bug_comments {
        bigint id PK
        bigint bug_id FK
        bigint author_id FK
        varchar body
    }
    test_cases {
        bigint id PK
        varchar code UK
        bigint project_id FK
        bigint author_id FK
        bigint related_bug_id FK
    }
    test_steps {
        bigint id PK
        bigint test_case_id FK
        int step_number
    }
```

### Full design including postponed tables

The diagram below is the longer-term target. Those extra tables are **not** in the current `schema.sql`.

```mermaid
erDiagram
    users ||--o{ bugs : reports
    users ||--o{ bugs : assigned_to
    users ||--o{ bug_comments : writes
    users ||--o{ bug_history : acts
    users ||--o{ test_cases : authors
    projects ||--o{ bugs : contains
    projects ||--o{ test_cases : contains
    projects ||--o{ test_suites : contains
    projects ||--o{ releases : contains
    bugs ||--o{ bug_comments : has
    bugs ||--o{ bug_history : has
    bugs |o--o{ test_cases : related_optional
    test_cases ||--o{ test_steps : has
    test_suites ||--o{ test_suite_cases : has
    test_cases ||--o{ test_suite_cases : listed_in
    test_suites ||--o{ test_runs : executed_as
    test_runs ||--o{ test_run_results : has
    test_cases ||--o{ test_run_results : snapshotted_in

    users {
        bigint id PK
        varchar code UK
        varchar username UK
        varchar full_name
        varchar email UK
        varchar password_hash
        varchar role
        varchar status
    }
    projects {
        bigint id PK
        varchar code UK
        varchar name
        varchar status
    }
    bugs {
        bigint id PK
        varchar code UK
        varchar title
        bigint project_id FK
        varchar status
        bigint assignee_id FK
        bigint reporter_id FK
    }
    bug_comments {
        bigint id PK
        bigint bug_id FK
        bigint author_id FK
        varchar body
    }
    bug_history {
        bigint id PK
        bigint bug_id FK
        varchar event_type
        bigint actor_id FK
    }
    test_cases {
        bigint id PK
        varchar code UK
        bigint project_id FK
        bigint author_id FK
        bigint related_bug_id FK
    }
    test_steps {
        bigint id PK
        bigint test_case_id FK
        int step_number
    }
    test_suites {
        bigint id PK
        varchar code UK
        bigint project_id FK
    }
    test_suite_cases {
        bigint suite_id PK_FK
        bigint test_case_id PK_FK
    }
    test_runs {
        bigint id PK
        varchar code UK
        bigint test_suite_id FK
        varchar status
    }
    test_run_results {
        bigint id PK
        bigint test_run_id FK
        bigint test_case_id FK
        varchar status
    }
    releases {
        bigint id PK
        varchar code UK
        bigint project_id FK
        varchar status
        date release_date
    }
```

---

## 6. Essential versus optional scope

### A. Initial six-table MVP (in `schema.sql` now)

`users`, `projects`, `bugs`, `bug_comments`, `test_cases`, `test_steps`.

Enough for login, projects, the bug lifecycle with comments, and test cases with steps. A junior developer can map these six tables to JPA entities.

### B. Postponed tables (later backend iterations)

Frontend modules keep using temporary in-memory data until these exist:

`bug_history`, `test_suites`, `test_suite_cases`, `test_runs`, `test_run_results`, `releases`.

Dashboard and Reports remain queries, not tables.

### C. Optional future enhancements

Still out of scope even after group B:

- `project_members` (placeholder on user details);
- `release_id` on bugs or test runs (explicitly absent in the UI);
- file attachments;
- `SEVERITY_CHANGED` history (specified in `PROJECT_CONTEXT.md` but not in `BUG_HISTORY_EVENT_TYPES`);
- `sessions` / refresh-token tables;
- PostgreSQL ENUM types instead of CHECK;
- Flyway / Liquibase.

### Suggested implementation order

1. Run `backend/src/main/resources/schema.sql` against a local PostgreSQL database.
2. Owner maps JPA `@Entity` classes 1:1 to the six MVP tables. Prefer `spring.jpa.hibernate.ddl-auto=validate`.
3. Add postponed tables only when the matching backend feature is implemented.

---

## 7. Design decisions requiring approval

### Nine questions from the analysis

1. **Should Users, reporters, assignees, comment authors and test-case authors all reference one `users` table?**  
   **Yes.** Merge `Person` and the Users catalog when seeding. Do not duplicate display names on comments or history.

2. **Should Test Steps have their own table or be stored inside a Test Case?**  
   **Own table `test_steps`.** The UI already treats steps as rows. JPA `@OneToMany` plus unique step number is easy to explain. JSONB hides the relationship.

3. **Should Test Suite membership use a junction table?**  
   **Yes.** A case may belong to many suites. Unique `(suite_id, test_case_id)` prevents duplicate membership. Same-project rule stays in the service.

4. **Should Test Run Results be stored separately from Test Runs?**  
   **Yes.** Result rows are both the run membership and the execution status. Do not also persist `testCaseIds`. Unique `(test_run_id, test_case_id)` prevents two results for the same case in one run.

5. **Should a Test Run store its own `project_id`, or derive the project through its Test Suite?**  
   **Derive through the suite** when `test_runs` is added: `test_runs.test_suite_id` → `test_suites.project_id`. Do not add `project_id` on the run. This table is postponed.

6. **Should bug assignees be optional?**  
   **Yes in the MVP.** `assignee_id` is nullable. `reporter_id` stays NOT NULL.

7. **Should a planned release be allowed to have no release date?**  
   **Yes when `releases` is added.** `release_date` is nullable. The table is postponed.

8. **Should dashboard statistics be calculated from existing records?**  
   **Yes.** No `dashboard_stats` table. The current DTO is fake sample data.

9. **Should Bugs and Test Runs be linked to Releases now?**  
   **No.** The frontend does not have `releaseId`. That is group C.

### Additional approvals needed

- Confirm `BIGINT` PK + unique `code` (not VARCHAR primary keys).
- Confirm REST exposes `code` so `/bugs/BUG-1001` can remain.
- Confirm `RESTRICT` on project/suite/case delete rather than silent orphans.
- Confirm `ddl-auto=validate` or owner-written SQL, not Hibernate inventing the schema.
- Unify people and users in seed data before PostgreSQL.

SQL and JPA classes are for the owner to write from this document.
