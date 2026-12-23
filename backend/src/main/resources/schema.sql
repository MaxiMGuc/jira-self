-- DefectFlow PostgreSQL schema — initial six-table MVP
-- Educational university/pet project. No seed data, no DROP, no ENUM types.
--
-- The PostgreSQL database itself must already exist. This script only
-- creates tables inside it.
--
-- CREATE TABLE IF NOT EXISTS / CREATE INDEX IF NOT EXISTS help the first
-- local run. They do NOT alter a table that already exists. Later design
-- changes need explicit ALTER statements or a disposable development schema
-- recreated from this file.
--
-- Readable codes such as BUG-1001 are unique display identifiers. Java
-- services will generate them later. This script does not insert rows.
--
-- Releases are persisted below. Test-run association is postponed
-- (add nullable test_runs.release_id later; do not put run ids on releases).
--
-- Service-layer rules (not enforced in SQL):
--   * bug and test-case status transitions;
--   * deactivate users instead of deleting them.

-- ---------------------------------------------------------------------------
-- 1. users
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS users (
    id              BIGINT GENERATED ALWAYS AS IDENTITY,
    code            VARCHAR(32)  NOT NULL,
    username        VARCHAR(40)  NOT NULL,
    full_name       VARCHAR(80)  NOT NULL,
    email           VARCHAR(120) NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    role            VARCHAR(32)  NOT NULL,
    status          VARCHAR(16)  NOT NULL DEFAULT 'ACTIVE',
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_users PRIMARY KEY (id),
    CONSTRAINT uq_users_code UNIQUE (code),
    CONSTRAINT chk_users_role CHECK (role IN ('ADMIN', 'PROJECT_MANAGER', 'QA', 'DEVELOPER')),
    CONSTRAINT chk_users_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

-- Case-insensitive uniqueness. No extra UNIQUE on username/email themselves.
CREATE UNIQUE INDEX IF NOT EXISTS uq_users_username_lower ON users (LOWER(username));
CREATE UNIQUE INDEX IF NOT EXISTS uq_users_email_lower ON users (LOWER(email));

-- ---------------------------------------------------------------------------
-- 2. projects
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS projects (
    id              BIGINT GENERATED ALWAYS AS IDENTITY,
    code            VARCHAR(32)   NOT NULL,
    name            VARCHAR(80)   NOT NULL,
    description     VARCHAR(1000) NOT NULL DEFAULT '',
    status          VARCHAR(16)   NOT NULL DEFAULT 'ACTIVE',
    owner_id        BIGINT,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_projects PRIMARY KEY (id),
    CONSTRAINT uq_projects_code UNIQUE (code),
    CONSTRAINT chk_projects_status CHECK (status IN ('ACTIVE', 'ON_HOLD', 'ARCHIVED')),
    CONSTRAINT fk_projects_owner
        FOREIGN KEY (owner_id) REFERENCES users (id) ON DELETE RESTRICT
);

-- idx_projects_owner_id is created in schema-alter.sql so existing databases
-- get the column first, then the index.

-- ---------------------------------------------------------------------------
-- 3. bugs
-- assignee_id may be NULL (unassigned). reporter_id is required.
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS bugs (
    id              BIGINT GENERATED ALWAYS AS IDENTITY,
    code            VARCHAR(32)   NOT NULL,
    title           VARCHAR(120)  NOT NULL,
    description     VARCHAR(2000) NOT NULL DEFAULT '',
    project_id      BIGINT        NOT NULL,
    status          VARCHAR(32)   NOT NULL DEFAULT 'OPEN',
    priority        VARCHAR(16)   NOT NULL,
    severity        VARCHAR(16)   NOT NULL,
    assignee_id     BIGINT,
    reporter_id     BIGINT        NOT NULL,
    environment     VARCHAR(120)  NOT NULL DEFAULT '',
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_bugs PRIMARY KEY (id),
    CONSTRAINT uq_bugs_code UNIQUE (code),
    CONSTRAINT chk_bugs_status CHECK (status IN (
        'OPEN', 'IN_PROGRESS', 'FIXED', 'READY_FOR_QA', 'REOPENED', 'VERIFIED', 'CLOSED'
    )),
    CONSTRAINT chk_bugs_priority CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    CONSTRAINT chk_bugs_severity CHECK (severity IN ('MINOR', 'MAJOR', 'CRITICAL', 'BLOCKER')),
    CONSTRAINT fk_bugs_project
        FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE RESTRICT,
    CONSTRAINT fk_bugs_assignee
        FOREIGN KEY (assignee_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_bugs_reporter
        FOREIGN KEY (reporter_id) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_bugs_project_id ON bugs (project_id);
CREATE INDEX IF NOT EXISTS idx_bugs_status ON bugs (status);
CREATE INDEX IF NOT EXISTS idx_bugs_assignee_id ON bugs (assignee_id);

-- ---------------------------------------------------------------------------
-- 4. bug_comments
-- Deleted with the parent bug (ON DELETE CASCADE).
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS bug_comments (
    id              BIGINT GENERATED ALWAYS AS IDENTITY,
    bug_id          BIGINT        NOT NULL,
    author_id       BIGINT        NOT NULL,
    body            VARCHAR(1000) NOT NULL,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_bug_comments PRIMARY KEY (id),
    CONSTRAINT fk_bug_comments_bug
        FOREIGN KEY (bug_id) REFERENCES bugs (id) ON DELETE CASCADE,
    CONSTRAINT fk_bug_comments_author
        FOREIGN KEY (author_id) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_bug_comments_bug_id ON bug_comments (bug_id);

-- ---------------------------------------------------------------------------
-- 5. test_cases
-- related_bug_id is optional; SET NULL if that bug is deleted.
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS test_cases (
    id              BIGINT GENERATED ALWAYS AS IDENTITY,
    code            VARCHAR(32)   NOT NULL,
    title           VARCHAR(120)  NOT NULL,
    description     VARCHAR(2000) NOT NULL DEFAULT '',
    preconditions   VARCHAR(2000) NOT NULL DEFAULT '',
    expected_result VARCHAR(2000) NOT NULL DEFAULT '',
    priority        VARCHAR(16)   NOT NULL,
    status          VARCHAR(16)   NOT NULL DEFAULT 'DRAFT',
    project_id      BIGINT        NOT NULL,
    author_id       BIGINT        NOT NULL,
    related_bug_id  BIGINT,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_test_cases PRIMARY KEY (id),
    CONSTRAINT uq_test_cases_code UNIQUE (code),
    CONSTRAINT chk_test_cases_priority CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    CONSTRAINT chk_test_cases_status CHECK (status IN ('DRAFT', 'READY', 'ACTIVE', 'ARCHIVED')),
    CONSTRAINT fk_test_cases_project
        FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE RESTRICT,
    CONSTRAINT fk_test_cases_author
        FOREIGN KEY (author_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_test_cases_related_bug
        FOREIGN KEY (related_bug_id) REFERENCES bugs (id) ON DELETE SET NULL
);

CREATE INDEX IF NOT EXISTS idx_test_cases_project_id ON test_cases (project_id);

-- ---------------------------------------------------------------------------
-- 6. test_steps
-- Deleted with the parent test case. Step numbers are unique per case.
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS test_steps (
    id              BIGINT GENERATED ALWAYS AS IDENTITY,
    test_case_id    BIGINT       NOT NULL,
    step_number     INTEGER      NOT NULL,
    action          VARCHAR(500) NOT NULL,
    expected_result VARCHAR(500) NOT NULL DEFAULT '',

    CONSTRAINT pk_test_steps PRIMARY KEY (id),
    CONSTRAINT uq_test_steps_case_number UNIQUE (test_case_id, step_number),
    CONSTRAINT chk_test_steps_step_number CHECK (step_number > 0),
    CONSTRAINT fk_test_steps_test_case
        FOREIGN KEY (test_case_id) REFERENCES test_cases (id) ON DELETE CASCADE
);

-- ---------------------------------------------------------------------------
-- 7. project_memberships
-- PENDING invitation does not grant project access. ACTIVE does.
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS project_memberships (
    id              BIGINT GENERATED ALWAYS AS IDENTITY,
    project_id      BIGINT       NOT NULL,
    user_id         BIGINT       NOT NULL,
    invited_by      BIGINT       NOT NULL,
    status          VARCHAR(16)  NOT NULL DEFAULT 'PENDING',
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    responded_at    TIMESTAMPTZ,

    CONSTRAINT pk_project_memberships PRIMARY KEY (id),
    CONSTRAINT uq_project_memberships_project_user UNIQUE (project_id, user_id),
    CONSTRAINT chk_project_memberships_status CHECK (status IN ('PENDING', 'ACTIVE', 'DECLINED')),
    CONSTRAINT fk_project_memberships_project
        FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE,
    CONSTRAINT fk_project_memberships_user
        FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_project_memberships_invited_by
        FOREIGN KEY (invited_by) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_project_memberships_user_id ON project_memberships (user_id);
CREATE INDEX IF NOT EXISTS idx_project_memberships_project_status ON project_memberships (project_id, status);

-- ---------------------------------------------------------------------------
-- 8. bug_history
-- Append-only audit. ON DELETE RESTRICT so history is not dropped with a bug.
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS bug_history (
    id              BIGINT GENERATED ALWAYS AS IDENTITY,
    bug_id          BIGINT        NOT NULL,
    actor_id        BIGINT        NOT NULL,
    event_type      VARCHAR(32)   NOT NULL,
    field_name      VARCHAR(64),
    old_value       VARCHAR(2000),
    new_value       VARCHAR(2000),
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_bug_history PRIMARY KEY (id),
    CONSTRAINT fk_bug_history_bug
        FOREIGN KEY (bug_id) REFERENCES bugs (id) ON DELETE RESTRICT,
    CONSTRAINT fk_bug_history_actor
        FOREIGN KEY (actor_id) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_bug_history_bug_id ON bug_history (bug_id);

-- ---------------------------------------------------------------------------
-- 9. test_suites
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS test_suites (
    id              BIGINT GENERATED ALWAYS AS IDENTITY,
    code            VARCHAR(32)   NOT NULL,
    project_id      BIGINT        NOT NULL,
    name            VARCHAR(80)   NOT NULL,
    description     VARCHAR(1000) NOT NULL DEFAULT '',
    created_by      BIGINT        NOT NULL,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_test_suites PRIMARY KEY (id),
    CONSTRAINT uq_test_suites_code UNIQUE (code),
    CONSTRAINT fk_test_suites_project
        FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE RESTRICT,
    CONSTRAINT fk_test_suites_created_by
        FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_test_suites_project_id ON test_suites (project_id);

-- ---------------------------------------------------------------------------
-- 10. test_suite_cases
-- Ordered membership. A case cannot appear twice in one suite.
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS test_suite_cases (
    id              BIGINT GENERATED ALWAYS AS IDENTITY,
    suite_id        BIGINT  NOT NULL,
    test_case_id    BIGINT  NOT NULL,
    position        INTEGER NOT NULL,

    CONSTRAINT pk_test_suite_cases PRIMARY KEY (id),
    CONSTRAINT uq_test_suite_cases_suite_case UNIQUE (suite_id, test_case_id),
    CONSTRAINT chk_test_suite_cases_position CHECK (position > 0),
    CONSTRAINT fk_test_suite_cases_suite
        FOREIGN KEY (suite_id) REFERENCES test_suites (id) ON DELETE CASCADE,
    CONSTRAINT fk_test_suite_cases_case
        FOREIGN KEY (test_case_id) REFERENCES test_cases (id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_test_suite_cases_case_id ON test_suite_cases (test_case_id);

-- ---------------------------------------------------------------------------
-- 11. test_runs
-- Historical snapshot of a suite at start time. Do not delete completed runs.
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS test_runs (
    id              BIGINT GENERATED ALWAYS AS IDENTITY,
    code            VARCHAR(32)  NOT NULL,
    suite_id        BIGINT       NOT NULL,
    project_id      BIGINT       NOT NULL,
    name            VARCHAR(80)  NOT NULL,
    status          VARCHAR(16)  NOT NULL,
    created_by      BIGINT       NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    started_at      TIMESTAMPTZ  NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at    TIMESTAMPTZ,

    CONSTRAINT pk_test_runs PRIMARY KEY (id),
    CONSTRAINT uq_test_runs_code UNIQUE (code),
    CONSTRAINT chk_test_runs_status CHECK (status IN ('IN_PROGRESS', 'COMPLETED', 'CANCELLED')),
    CONSTRAINT fk_test_runs_suite
        FOREIGN KEY (suite_id) REFERENCES test_suites (id) ON DELETE RESTRICT,
    CONSTRAINT fk_test_runs_project
        FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE RESTRICT,
    CONSTRAINT fk_test_runs_created_by
        FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_test_runs_project_id ON test_runs (project_id);
CREATE INDEX IF NOT EXISTS idx_test_runs_suite_id ON test_runs (suite_id);
CREATE INDEX IF NOT EXISTS idx_test_runs_status ON test_runs (status);

-- ---------------------------------------------------------------------------
-- 12. test_results
-- case_code / case_title / expected_result are snapshots.
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS test_results (
    id              BIGINT GENERATED ALWAYS AS IDENTITY,
    run_id          BIGINT        NOT NULL,
    test_case_id    BIGINT        NOT NULL,
    case_code       VARCHAR(32)   NOT NULL,
    case_title      VARCHAR(120)  NOT NULL,
    preconditions   VARCHAR(2000) NOT NULL DEFAULT '',
    expected_result VARCHAR(2000) NOT NULL DEFAULT '',
    status          VARCHAR(16)   NOT NULL DEFAULT 'NOT_RUN',
    actual_result   VARCHAR(2000) NOT NULL DEFAULT '',
    comment         VARCHAR(1000) NOT NULL DEFAULT '',
    executed_by     BIGINT,
    executed_at     TIMESTAMPTZ,
    bug_id          BIGINT,

    CONSTRAINT pk_test_results PRIMARY KEY (id),
    CONSTRAINT uq_test_results_run_case UNIQUE (run_id, test_case_id),
    CONSTRAINT chk_test_results_status CHECK (status IN (
        'NOT_RUN', 'IN_PROGRESS', 'PASS', 'FAIL', 'BLOCKED', 'SKIPPED'
    )),
    CONSTRAINT fk_test_results_run
        FOREIGN KEY (run_id) REFERENCES test_runs (id) ON DELETE RESTRICT,
    CONSTRAINT fk_test_results_case
        FOREIGN KEY (test_case_id) REFERENCES test_cases (id) ON DELETE RESTRICT,
    CONSTRAINT fk_test_results_executed_by
        FOREIGN KEY (executed_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_test_results_bug
        FOREIGN KEY (bug_id) REFERENCES bugs (id) ON DELETE SET NULL
);

CREATE INDEX IF NOT EXISTS idx_test_results_run_id ON test_results (run_id);
CREATE INDEX IF NOT EXISTS idx_test_results_status ON test_results (status);

-- ---------------------------------------------------------------------------
-- 13. test_step_results
-- Step text is snapshotted. Deleted with the parent test result only.
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS test_step_results (
    id              BIGINT GENERATED ALWAYS AS IDENTITY,
    result_id       BIGINT        NOT NULL,
    step_number     INTEGER       NOT NULL,
    action          VARCHAR(500)  NOT NULL,
    expected_result VARCHAR(500)  NOT NULL DEFAULT '',
    status          VARCHAR(16)   NOT NULL DEFAULT 'NOT_RUN',
    actual_result   VARCHAR(2000) NOT NULL DEFAULT '',
    comment         VARCHAR(1000) NOT NULL DEFAULT '',
    executed_by     BIGINT,
    executed_at     TIMESTAMPTZ,

    CONSTRAINT pk_test_step_results PRIMARY KEY (id),
    CONSTRAINT uq_test_step_results_result_step UNIQUE (result_id, step_number),
    CONSTRAINT chk_test_step_results_step_number CHECK (step_number > 0),
    CONSTRAINT chk_test_step_results_status CHECK (status IN (
        'NOT_RUN', 'IN_PROGRESS', 'PASS', 'FAIL', 'BLOCKED', 'SKIPPED'
    )),
    CONSTRAINT fk_test_step_results_result
        FOREIGN KEY (result_id) REFERENCES test_results (id) ON DELETE CASCADE,
    CONSTRAINT fk_test_step_results_executed_by
        FOREIGN KEY (executed_by) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_test_step_results_result_id ON test_step_results (result_id);

-- ---------------------------------------------------------------------------
-- 14. releases
-- One version string per project. Test runs are not linked in this phase.
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS releases (
    id              BIGINT GENERATED ALWAYS AS IDENTITY,
    code            VARCHAR(32)   NOT NULL,
    version         VARCHAR(40)   NOT NULL,
    name            VARCHAR(80)   NOT NULL,
    description     VARCHAR(1000) NOT NULL DEFAULT '',
    status          VARCHAR(16)   NOT NULL,
    target_date     DATE          NOT NULL,
    released_at     TIMESTAMPTZ,
    project_id      BIGINT        NOT NULL,
    created_by      BIGINT        NOT NULL,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_releases PRIMARY KEY (id),
    CONSTRAINT uq_releases_code UNIQUE (code),
    CONSTRAINT uq_releases_project_version UNIQUE (project_id, version),
    CONSTRAINT chk_releases_status CHECK (status IN ('PLANNED', 'IN_PROGRESS', 'RELEASED', 'CANCELLED')),
    CONSTRAINT fk_releases_project
        FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE RESTRICT,
    CONSTRAINT fk_releases_created_by
        FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT
);

CREATE INDEX IF NOT EXISTS idx_releases_project_id ON releases (project_id);
CREATE INDEX IF NOT EXISTS idx_releases_status ON releases (status);

-- Case-insensitive uniqueness per project (v1 and V1 collide). DROP of the
-- original case-sensitive UNIQUE is idempotent for existing databases.
ALTER TABLE releases DROP CONSTRAINT IF EXISTS uq_releases_project_version;
CREATE UNIQUE INDEX IF NOT EXISTS uq_releases_project_version_ci
    ON releases (project_id, lower(version));

-- Optional link from an existing test run. Added after `releases` exists.
-- ON DELETE RESTRICT keeps historical runs if a release row is removed later.
ALTER TABLE test_runs ADD COLUMN IF NOT EXISTS release_id BIGINT;

ALTER TABLE test_runs DROP CONSTRAINT IF EXISTS fk_test_runs_release;

ALTER TABLE test_runs
    ADD CONSTRAINT fk_test_runs_release
    FOREIGN KEY (release_id) REFERENCES releases (id) ON DELETE RESTRICT;

CREATE INDEX IF NOT EXISTS idx_test_runs_release_id ON test_runs (release_id);

-- One quality gate per release. Existing releases get default thresholds below.
CREATE TABLE IF NOT EXISTS release_quality_gates (
    id                           BIGINT GENERATED ALWAYS AS IDENTITY,
    release_id                   BIGINT        NOT NULL,
    minimum_pass_rate_percent    INTEGER       NOT NULL,
    maximum_failed               INTEGER       NOT NULL,
    maximum_blocked              INTEGER       NOT NULL,
    maximum_not_run              INTEGER       NOT NULL,
    maximum_in_progress_runs     INTEGER       NOT NULL,
    minimum_completed_runs       INTEGER       NOT NULL,
    created_at                   TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at                   TIMESTAMPTZ   NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_release_quality_gates PRIMARY KEY (id),
    CONSTRAINT uq_release_quality_gates_release UNIQUE (release_id),
    CONSTRAINT chk_rqg_pass_rate CHECK (minimum_pass_rate_percent BETWEEN 0 AND 100),
    CONSTRAINT chk_rqg_maximum_failed CHECK (maximum_failed >= 0),
    CONSTRAINT chk_rqg_maximum_blocked CHECK (maximum_blocked >= 0),
    CONSTRAINT chk_rqg_maximum_not_run CHECK (maximum_not_run >= 0),
    CONSTRAINT chk_rqg_maximum_in_progress_runs CHECK (maximum_in_progress_runs >= 0),
    CONSTRAINT chk_rqg_minimum_completed_runs CHECK (minimum_completed_runs >= 0),
    CONSTRAINT fk_rqg_release
        FOREIGN KEY (release_id) REFERENCES releases (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_release_quality_gates_release_id ON release_quality_gates (release_id);

INSERT INTO release_quality_gates (
    release_id,
    minimum_pass_rate_percent,
    maximum_failed,
    maximum_blocked,
    maximum_not_run,
    maximum_in_progress_runs,
    minimum_completed_runs
)
SELECT
    release.id,
    95,
    0,
    0,
    0,
    0,
    1
FROM releases release
WHERE NOT EXISTS (
    SELECT 1
    FROM release_quality_gates gate
    WHERE gate.release_id = release.id
);
