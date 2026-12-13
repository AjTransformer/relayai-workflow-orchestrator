CREATE TABLE runs (
    id VARCHAR(50) PRIMARY KEY,
    workflow_id VARCHAR(100) NOT NULL,
    definition JSON NOT NULL,
    input JSON NOT NULL,
    status VARCHAR(24) NOT NULL,
    node_id VARCHAR(100),
    visit INT NOT NULL DEFAULT 1,
    reason VARCHAR(1024),
    started_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    finished_at TIMESTAMP(6),
    FOREIGN KEY (workflow_id) REFERENCES workflows(id),
    INDEX (workflow_id, started_at)
);
CREATE TABLE steps (
    run_id VARCHAR(50) NOT NULL,
    visit INT NOT NULL,
    attempt INT NOT NULL,
    node_id VARCHAR(100) NOT NULL,
    type VARCHAR(32) NOT NULL,
    status VARCHAR(24) NOT NULL,
    input JSON,
    output JSON,
    reason VARCHAR(1024),
    started_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    duration_ms BIGINT,
    PRIMARY KEY (run_id, visit, attempt),
    FOREIGN KEY (run_id) REFERENCES runs(id)
);
CREATE TABLE jobs (
    run_id VARCHAR(50) PRIMARY KEY,
    ready_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    lease_until TIMESTAMP(6),
    owner VARCHAR(50),
    INDEX (ready_at, lease_until),
    FOREIGN KEY (run_id) REFERENCES runs(id)
);
