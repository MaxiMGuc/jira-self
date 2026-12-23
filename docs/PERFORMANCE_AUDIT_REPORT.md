# DefectFlow — Database and backend performance audit

**Phase:** 5 (analysis only)  
**Date:** 2026-11-05  
**Method:** static inspection of controllers, services, repositories, entities, `schema.sql` / `schema-alter.sql`, and frontend list/detail loaders.  
**Measurements:** none. No `EXPLAIN ANALYZE`, no volume sampling, no production database. Findings below are from code structure. Impact at a given row count is a hypothesis unless marked as a confirmed anti-pattern in the source.

Pass-rate and cancelled-run exclusion rules were **not** treated as defects.

---

## 1. Executive summary

The backend is a small layered Spring Data JPA API with **no `Pageable` usage**. List endpoints return every visible row. Pagination, search, and sort live in the React hooks after the full JSON payload arrives.

The most expensive confirmed patterns:

1. **Test run lists join-fetch every `test_results` row** and serialize result summaries for every run (`GET /api/test-runs`).
2. **Test suite lists join-fetch every suite membership** (`GET /api/test-suites`).
3. **Test case lists join-fetch every step** (`GET /api/test-cases`).
4. **Dashboard recent activity loads all matching `bug_history` rows**, then keeps eight in Java.
5. **Admin global dashboard loads every bug** into memory to count statuses.
6. **Project list issues three `COUNT` queries per project**.
7. **Bug list has no fetch-join** for project/assignee/reporter; JSON mapping can lazy-load associations (Open Session in View is not disabled).

Quality overview, quality gates, and project-report **execution metrics** already use SQL `GROUP BY` and exclude `CANCELLED` runs in JPQL. Those paths are comparatively sound.

At university-demo size (tens of projects, hundreds of bugs) the app can still feel fine. The same code will degrade as runs, results, history, and catalog size grow, because cost is **linear in the full dataset**, not in the page size.

---

## 2. Inspected modules

| Module | Primary types |
| --- | --- |
| Dashboard | `DashboardController`, `DashboardService` |
| Reports | `ReportController`, `ReportService` |
| Projects | `ProjectController`, `ProjectService`, `ProjectRepository` |
| Membership | `ProjectMembershipController`, `ProjectMembershipRepository`, `AccessService` |
| Bugs | `BugController`, `BugService`, `BugRepository`, comments/history repositories |
| Test cases | `TestCaseController`, `TestCaseService`, `TestCaseRepository` |
| Test suites | `TestSuiteController`, `TestSuiteService`, `TestSuiteRepository` |
| Test runs | `TestRunController`, `TestRunService`, `TestRunRepository`, `TestResultRepository` |
| Releases / quality | `ReleaseController`, `ReleaseService`, `QualityGateService`, `ReleaseRepository` |
| Users | `UserController`, `UserRepository` |
| Frontend lists | `useProjectList`, `useBugList`, `useTestCaseList`, `useTestSuiteList`, `useTestRunList`, `useReleaseList`, `useUserList`; `ProjectDetailsPage`, `ReleaseDetailsPage`, `ReportsPage`, `DashboardPage` |
| Schema | `schema.sql`, `schema-alter.sql` |

`spring.jpa.open-in-view` is not set; Spring Boot default remains **true**.

---

## 3. Confirmed performance problems

These are visible in source without needing timings.

### P1 — HIGH — Test run list hydrates all results

- **File / method:** `TestRunRepository.findByProjectIdIn` / `findByReleaseId`; `TestRunService.findVisible`; `TestRunController.findAll`; `TestRunDtos.TestRunResponse.from`
- **Endpoint:** `GET /api/test-runs`, `GET /api/test-runs?projectCode=`, `GET /api/test-runs?releaseCode=`
- **Pattern:** `left join fetch run.results` on every listed run. The DTO then counts statuses in Java and embeds `results` summaries (`caseCode`, `status`, etc.).
- **Why expensive:** payload and Hibernate graph grow with (runs × cases per suite), not with UI page size (8).
- **Impact:** list page and release details (`listTestRuns`) both pull the full graph. `useTestRunList` also loads suites and releases in parallel.
- **Evidence:** `TestRunRepository` lines 35–45 and 47–57; `TestRunController.findAll` maps `TestRunResponse::from`; `useTestRunList.reload` calls `listTestRuns()` with no pagination params.
- **Minimal improvement:** list query without `results`; return counts via `GROUP BY` (or stored counters). Keep `join fetch results` for `GET /api/test-runs/{code}` only.

### P2 — HIGH — Test suite list hydrates all memberships

- **File / method:** `TestSuiteRepository.findByProjectIdIn`; `TestSuiteService.findVisible`
- **Endpoint:** `GET /api/test-suites`
- **Pattern:** `left join fetch suite.cases membership left join fetch membership.testCase` for every suite in visible projects.
- **Why expensive:** a suite of 200 cases is fully loaded even for a table that shows name and counts.
- **Evidence:** `TestSuiteRepository.findByProjectIdIn`; frontend `useTestSuiteList` / `useTestRunList` call `listTestSuites()`.
- **Minimal improvement:** list DTO with `caseCount` (`count` query or size subquery). Fetch cases only on `GET /api/test-suites/{code}`.

### P3 — HIGH — Test case list hydrates all steps

- **File / method:** `TestCaseRepository.findByProjectIdInWithSteps`; `TestCaseService.findAll`
- **Endpoint:** `GET /api/test-cases`
- **Pattern:** `left join fetch testCase.steps` for every visible case.
- **Why expensive:** list UI does not need step bodies; steps can dominate row width.
- **Evidence:** `TestCaseService.findAll`; `TestCaseController` GET list; `useTestCaseList` pages in the browser.
- **Minimal improvement:** list without steps; load steps on details (`findByCodeWithSteps` already exists).

### P4 — HIGH — Dashboard recent activity has no SQL limit

- **File / method:** `BugHistoryRepository.findRecentByProjectIds`; `DashboardService.recentHistory`
- **Endpoint:** `GET /api/dashboard`, `GET /api/dashboard?projectCode=`
- **Pattern:** JPQL `order by history.createdAt desc` with **no `LIMIT`**. Java keeps the first 8.
- **Why expensive:** every history row for the visible projects is loaded (with `join fetch` actor and bug).
- **Evidence:** `findRecentByProjectIds`; `recentHistory` loop `if (items.size() >= 8) break`. Admin path passes all project ids from `projectRepository.findAll()`.
- **Minimal improvement:** `setMaxResults(8)` / `LIMIT 8` in the query. Optional index on `bug_history(created_at DESC)` (see §6).

### P5 — HIGH — Admin dashboard loads all bugs to count statuses

- **File / method:** `DashboardService.adminDashboard`
- **Endpoint:** `GET /api/dashboard` (ADMIN, no `projectCode`)
- **Pattern:** `bugRepository.findAll()` then stream-count by status.
- **Why expensive:** full entity materialization for a handful of counters. Reports already have `countStatusesByProjectId`.
- **Evidence:** `adminDashboard` lines using `findAll()` and `addStatusCounts`.
- **Note:** the current **global** `DashboardPage` does **not** call `/api/dashboard`; project workspace does (`ProjectDetailsPage` with `projectCode`). The method remains live API.
- **Minimal improvement:** `GROUP BY status` (and `count()`), same style as `BugRepository.countStatusesByProjectId`.

### P6 — HIGH — No API pagination; UI paginates after full download

- **File / method:** all list controllers; `useBugList`, `useTestCaseList`, `useTestSuiteList`, `useTestRunList`, `useReleaseList`, `useUserList`, `useProjectList`
- **Endpoints:** `GET /api/bugs`, `/api/test-cases`, `/api/test-suites`, `/api/test-runs`, `/api/releases`, `/api/users`, `/api/projects`
- **Pattern:** backend `List<…>`; frontend `PAGE_SIZE` 8–9 after filter/sort in memory.
- **Why expensive:** network, JSON parse, and Hibernate work ignore the page the user sees.
- **Evidence:** no `Pageable` in `backend/src`; hooks set `page` only after `reload` fetched everything.
- **Minimal improvement:** optional query params `page`/`size`/`sort` later; at minimum stop embedding child collections on list DTOs (P1–P3) before adding Spring Data pagination.

### P7 — MEDIUM — Project cards: 3 COUNT queries per project

- **File / method:** `ProjectService.toResponse`; `ProjectController.findAll`
- **Endpoint:** `GET /api/projects`
- **Pattern:** for each project: `countByProjectIdAndStatus` (members), `bugRepository.countByProjectId`, `testCaseRepository.countByProjectId`.
- **Why expensive:** 1 + 3N round-trips. Called from dashboard, bugs, test cases, reports, project details, release details, test-run list.
- **Evidence:** `toResponse`; `ProjectController.findAll` `.map(projectService::toResponse)`.
- **Minimal improvement:** one native/JPQL query returning `projectId, memberCount, bugCount, caseCount` for the id list, or omit counts on list and keep them on details.

### P8 — MEDIUM — Bug list association loads without fetch-join

- **File / method:** `BugRepository.findByProjectIdIn`; `BugService.findVisible`; `BugResponse.from`
- **Endpoint:** `GET /api/bugs`
- **Pattern:** `findByProjectIdIn` is a derived query (no `join fetch`). `BugResponse.from` reads `project`, `owner`, `assignee`, `reporter`.
- **Why expensive:** with Open Session in View, each association can become a separate SELECT (classic N+1). Indexes on `project_id` / `assignee_id` help each lookup, not the round-trip count.
- **Evidence:** `BugRepository.findByProjectIdIn`; `BugResponse.from`; `open-in-view` not disabled.
- **Minimal improvement:** `join fetch` project, assignee, reporter (and owner if needed) on the list query, or a DTO projection.

### P9 — MEDIUM — Project workspace loads every visible bug for one project pipeline

- **File / method:** `ProjectDetailsPage.loadWorkspace`; `listBackendBugs`
- **Endpoints:** `GET /api/projects` + `GET /api/dashboard?projectCode=` + `GET /api/bugs`
- **Pattern:** dashboard already has per-status counts; the page still downloads **all visible bugs**, then `filter` by `current.id`.
- **Why expensive:** extra full bug list (and P8) for a pipeline of one project.
- **Evidence:** `ProjectDetailsPage` `listBackendBugs(projects)` then `filter((bug) => bug.projectId === current.id)`.
- **Minimal improvement:** backend bug filter `?projectId=` / `projectCode=`, or use dashboard status counts only for the pipeline.

### P10 — MEDIUM — Release details loads all bugs to count them

- **File / method:** `ReleaseDetailsPage.load`
- **Endpoints:** `GET /api/bugs` plus runs, suites, quality, quality-gate
- **Pattern:** `listBackendBugs` then `filter` by project to set `bugCount`.
- **Evidence:** `setBugCount(nextBugs.filter(...).length)`.
- **Minimal improvement:** use project DTO `bugCount` from `GET /api/projects` (already computed) or a count endpoint.

### P11 — MEDIUM — Test run create: one step-fetch per suite case

- **File / method:** `TestRunService.create`
- **Endpoint:** `POST /api/test-runs`
- **Pattern:** after `findByCodeWithCases`, loop `testCaseRepository.findByIdWithSteps(id)` per membership.
- **Why expensive:** N extra queries for a suite of N cases (membership already has `testCase`, but not steps).
- **Evidence:** loop at `create` lines 94–99.
- **Minimal improvement:** one query `where testCase.id in :ids` with `join fetch steps`.

### P12 — MEDIUM — PM dashboard membership counts in a loop

- **File / method:** `DashboardService.projectManagerDashboard`
- **Endpoint:** `GET /api/dashboard` (PROJECT_MANAGER)
- **Pattern:** `for (Long projectId : projectIds) { count ACTIVE; count PENDING; }`
- **Evidence:** loop in `projectManagerDashboard`.
- **Minimal improvement:** two grouped queries `group by project_id, status` for the owner’s projects.

### P13 — LOW — Pending-invite count loads entities

- **File / method:** `DashboardService.qaDashboard` / `developerDashboard`
- **Pattern:** `membershipRepository.findByUserIdAndStatus(...).size()` instead of `count`.
- **Minimal improvement:** `countByUserIdAndStatus`.

### P14 — LOW — Quality overview and quality gate each run the same aggregates

- **File / method:** `ReleaseService.quality`; `QualityGateService.evaluate`
- **Endpoints:** `GET /api/releases/{code}/quality` and `.../quality-gate` (Release details fires both)
- **Pattern:** both call `countStatusesByReleaseId` and `countStatusesByReleaseIdExcludingRunStatus`.
- **Impact:** duplicate SQL on one page load. Correctness is fine.
- **Minimal improvement:** one service method returning both DTOs, or frontend using gate evaluation numbers for the overview. **Do not** change formulas.

---

## 4. Potential risks (need measurements)

| ID | Priority | Hypothesis | Why not confirmed |
| --- | --- | --- | --- |
| R1 | MEDIUM | `countStatusesByProjectIdExcludingRunStatus` (join `TestResult` → `TestRun` → project, `status <> CANCELLED`) may seq-scan `test_results` at large volume | No `EXPLAIN`. Existing `idx_test_results_run_id` and `idx_test_runs_project_id` / `status` may be enough. |
| R2 | MEDIUM | Report trend queries `group by (created_at at time zone 'UTC')::date` with `created_at >= :from` lack btree on `bugs.created_at` / `test_runs.created_at` | Filter selectivity unknown; 90d on a small table is cheap. |
| R3 | LOW | `GET /api/releases/{code}/quality-gate` is `@Transactional` and `ensureDefault` may **insert** a gate row on read | Correctness/write-on-GET more than CPU; measure only if extra writes show up. |
| R4 | LOW | `findByCodeWithResults` join-fetches results **and** `result.bug` for one run | Appropriate for details; measure if step-less detail payload is still large. Steps are loaded separately on `GET .../results/{id}`. |
| R5 | LOW | Admin `GET /api/users` + Dashboard create-project `listUsers` | User table should stay small. |
| R6 | LOW | `AccessService.visibleProjectIds` admin uses `projectRepository.findAll()` | Project count is expected to stay small. |

Do not treat these as proven bottlenecks.

---

## 5. Findings table

| ID | Pri | Endpoint / operation | File / method | Evidence |
| --- | --- | --- | --- | --- |
| P1 | HIGH | `GET /api/test-runs` | `TestRunRepository.findByProjectIdIn`, `TestRunResponse.from` | `join fetch run.results`; list DTO embeds summaries |
| P2 | HIGH | `GET /api/test-suites` | `TestSuiteRepository.findByProjectIdIn` | `join fetch suite.cases` + `testCase` |
| P3 | HIGH | `GET /api/test-cases` | `TestCaseService.findAll` | `findByProjectIdInWithSteps` |
| P4 | HIGH | `GET /api/dashboard` | `BugHistoryRepository.findRecentByProjectIds` | no LIMIT; Java truncates to 8 |
| P5 | HIGH | `GET /api/dashboard` ADMIN | `DashboardService.adminDashboard` | `bugRepository.findAll()` |
| P6 | HIGH | all list GETs | controllers + `use*List` | no `Pageable`; client `PAGE_SIZE` |
| P7 | MEDIUM | `GET /api/projects` | `ProjectService.toResponse` | 3 counts per row |
| P8 | MEDIUM | `GET /api/bugs` | `BugRepository.findByProjectIdIn` | no fetch-join; DTO touches associations |
| P9 | MEDIUM | Project workspace | `ProjectDetailsPage.loadWorkspace` | full `/api/bugs` then filter |
| P10 | MEDIUM | Release details | `ReleaseDetailsPage.load` | full `/api/bugs` for a count |
| P11 | MEDIUM | `POST /api/test-runs` | `TestRunService.create` | per-case `findByIdWithSteps` |
| P12 | MEDIUM | PM dashboard | `projectManagerDashboard` | per-project membership counts |
| P13 | LOW | QA/DEV dashboard | `findByUserIdAndStatus().size()` | entity list for a count |
| P14 | LOW | Release details | `quality` + `evaluate` | duplicate GROUP BY |

---

## 6. Index recommendations

Existing indexes (do **not** duplicate):

- `users`: unique `LOWER(username)`, `LOWER(email)`
- `projects`: `idx_projects_owner_id`
- `bugs`: `project_id`, `status`, `assignee_id`, unique `code`
- `bug_comments(bug_id)`, `bug_history(bug_id)`
- `project_memberships(user_id)`, `(project_id, status)`
- `test_cases(project_id)`
- `test_suites(project_id)`, `test_suite_cases(test_case_id)`
- `test_runs(project_id)`, `(suite_id)`, `(status)`, `(release_id)`
- `test_results(run_id)`, `(status)`
- `test_step_results(result_id)`
- `releases(project_id)`, `(status)`, unique `(project_id, lower(version))`
- `release_quality_gates(release_id)`

| Proposed | Table | Columns | Supports | Benefit | Write/storage cost | Already exists? |
| --- | --- | --- | --- | --- | --- | --- |
| A | `bug_history` | `(created_at DESC)` | P4 recent activity `ORDER BY created_at DESC` + LIMIT | Avoid sorting the full history table when limited | Extra index on a growing log table | **No** (`idx_bug_history_bug_id` only) |
| B | `bugs` | `(created_at)` | Report `countCreatedByDay/Week` `created_at >= :from` | Range scan for 7d/30d/90d | Modest; bugs are insert-heavy | **No** |
| C | `test_runs` | `(created_at)` | Same trends on runs | Same as B | Modest | **No** |
| D | `test_cases` | `(author_id)` | `countByAuthorId` (QA dashboard) | Index-only count | Low | **No** |
| E | `project_memberships` | `(user_id, status)` | `findActiveProjectIdsByUserId`, pending invites | Combines filter already split across `user_id` and status | Low; slightly overlaps `idx_project_memberships_user_id` | **No composite**; `user_id` alone exists |
| F (optional) | `bugs` | `(project_id, status)` | Report/dashboard status counts per project | May beat `idx_bugs_project_id` + filter | Overlaps `idx_bugs_project_id` | Partial (`project_id` and `status` **separately**) |

**Do not add** copies of `idx_releases_project_id`, `idx_test_runs_release_id`, or `idx_release_quality_gates_release_id` (already in `schema.sql` and `schema-alter.sql`).

**Do not add** `(test_results.status)` duplicate. A composite `(run_id, status)` is optional only after measuring R1; `run_id` already exists.

Indexes will not fix P1–P3 (over-fetch). Add indexes only after LIMIT/list-DTO changes, or if EXPLAIN shows seq scans on history/trends.

---

## 7. Dashboard and Reports analysis

### SQL vs Java

| Metric | Where | How |
| --- | --- | --- |
| Project execution stats | `DashboardService.addExecutionStats` | SQL `countStatusesByProjectId` + `countStatusesByProjectIdExcludingRunStatus` |
| Global ADMIN bug statuses | `adminDashboard` | **Java** over `findAll()` |
| PM/QA/DEV bug statuses | dashboard role methods | **Java** over `findByProjectIdIn` / `findByAssigneeId` |
| Recent activity | `recentHistory` | SQL fetch **all**, Java limit 8 |
| Recent runs | `recentRuns` | `findByProjectIdIn` (**includes all results**, P1) then Java sort/limit 5 |
| Report summary counts | `ReportService.overview` | SQL `countByProjectId*` |
| Report bug breakdowns | same | SQL `GROUP BY` status/priority/severity |
| Report testing metrics | same | SQL grouped counts; cancelled runs excluded on results |
| Report release gates | same | SQL grouped counts per release + `evaluateFromCounts` in memory (no extra per-release result load) |
| Report trends | same | native `GROUP BY` date/week |
| Release quality | `ReleaseService.quality` | SQL grouped counts; cancelled excluded |
| Quality gate | `QualityGateService.evaluate` | same SQL helpers |

Cancelled-run exclusion for **result** metrics is consistent in:

- `countStatusesByReleaseIdExcludingRunStatus`
- `countStatusesByProjectIdExcludingRunStatus`
- `countStatusesByReleaseForProjectExcludingRunStatus`

Run-status totals still **include** `CANCELLED` as a run count (intentional). Do not change that in a performance pass.

### Repeated work

- Project dashboard execution stats and report testing section use the same repository aggregations independently (separate HTTP calls). Acceptable.
- Release details: quality + gate duplicate those aggregations (P14).
- Global `GET /api/dashboard` is unused by `DashboardPage` (projects list only). Project dashboard **is** used.

### Pagination / filter

Reports take `projectCode` + `period`. Dashboard project path takes `projectCode`. Lists used by reports (`GET /api/projects`) still pull all projects with per-row counts (P7).

---

## 8. Recommended fix order

1. **P4** — `LIMIT 8` on recent history (tiny, safe, no API change if the DTO stays 8 items).
2. **P1 / P2 / P3** — stop join-fetching children on **list** endpoints; keep details as they are. **API JSON may shrink** (list payloads today include nested results/cases/steps). Coordinate with the frontend before changing contracts.
3. **P5 / P12 / P13** — replace entity loads with `GROUP BY` / `count` on dashboard.
4. **P8** — fetch-join or DTO for bug list (no contract change if fields stay).
5. **P7** — batch project counts.
6. **P9 / P10 / useTestRunList extra suite+release fetches** — frontend: do not download catalogs only to count or filter.
7. **P11** — batch step fetch on run create.
8. **P6** — real pagination only after list DTOs are slim; needs API query params (out of scope until approved).
9. Indexes **A–D** after EXPLAIN on a realistic dump; **F** only if status counts still seq-scan.

---

## 9. Risks of proposed optimizations

| Change | Risk |
| --- | --- |
| Slimmer list DTOs (no nested results/steps/cases) | Breaks UI that reads those arrays from the list response (`TestRunResponse.results`, suite `cases`, case `steps`) |
| SQL `LIMIT` on history | Must keep the same order (`createdAt desc, id desc`) |
| Fetch-join on bugs | Cartesian risk if other collections are added later; current Bug has no `OneToMany` of comments |
| Pagination | New contract; frontend rewrite of every `use*List` |
| Composite indexes | Extra write cost; overlap with existing single-column indexes |
| Combining quality + gate into one endpoint | API contract change |
| Caching | Stale membership/metrics; **out of scope** and easy to get wrong |

---

## 10. Items that should not be changed (this performance work)

- Pass-rate definition (`PASS / (PASS+FAIL+BLOCKED+SKIPPED)`, `null` if none executed).
- Excluding **CANCELLED** run results from result metrics and gates.
- Role and membership authorization.
- Session cookie / CSRF authentication.
- Quality-gate thresholds and `RELEASED` 409 behavior.
- Case-insensitive release version uniqueness.
- Hibernate `ddl-auto=validate` and schema-in-SQL approach.
- Inventing Redis, Spring Cache, or extra modules for a university MVP.

---

## Verification of this phase

- No Java, TypeScript, SQL, or configuration was modified for this audit.
- This file is the only intended addition.
- No indexes were created.
- No database commands were run.
}
