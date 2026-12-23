-- Safe upgrades for databases created before owner_id / membership / history.
-- Spring SQL init splits statements on ';', so this file must not use DO $$ blocks.

ALTER TABLE projects ADD COLUMN IF NOT EXISTS owner_id BIGINT;

ALTER TABLE projects DROP CONSTRAINT IF EXISTS fk_projects_owner;

ALTER TABLE projects
    ADD CONSTRAINT fk_projects_owner
    FOREIGN KEY (owner_id) REFERENCES users (id) ON DELETE RESTRICT;

CREATE INDEX IF NOT EXISTS idx_projects_owner_id ON projects (owner_id);

-- Existing databases created before releases. CREATE TABLE IF NOT EXISTS
-- does not drop data. Do not DROP this table.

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

ALTER TABLE test_runs ADD COLUMN IF NOT EXISTS release_id BIGINT;

ALTER TABLE test_runs DROP CONSTRAINT IF EXISTS fk_test_runs_release;

ALTER TABLE test_runs
    ADD CONSTRAINT fk_test_runs_release
    FOREIGN KEY (release_id) REFERENCES releases (id) ON DELETE RESTRICT;

CREATE INDEX IF NOT EXISTS idx_test_runs_release_id ON test_runs (release_id);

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

ALTER TABLE releases DROP CONSTRAINT IF EXISTS uq_releases_project_version;
CREATE UNIQUE INDEX IF NOT EXISTS uq_releases_project_version_ci
    ON releases (project_id, lower(version));
