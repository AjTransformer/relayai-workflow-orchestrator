CREATE TABLE approvals (
    id VARCHAR(50) PRIMARY KEY,
    run_id VARCHAR(50) NOT NULL,
    visit INT NOT NULL,
    attempt INT NOT NULL,
    message TEXT NOT NULL,
    status VARCHAR(24) NOT NULL,
    decided_by VARCHAR(100),
    decided_at TIMESTAMP(6),
    UNIQUE (run_id, visit),
    INDEX (status),
    FOREIGN KEY (run_id, visit, attempt) REFERENCES steps(run_id, visit, attempt)
);
CREATE TABLE ai_invocations (
    run_id VARCHAR(50) NOT NULL,
    visit INT NOT NULL,
    attempt INT NOT NULL,
    invocation INT NOT NULL,
    prompt_tokens INT NOT NULL,
    completion_tokens INT NOT NULL,
    validation_error VARCHAR(1024),
    PRIMARY KEY (run_id, visit, attempt, invocation),
    FOREIGN KEY (run_id, visit, attempt) REFERENCES steps(run_id, visit, attempt)
);
