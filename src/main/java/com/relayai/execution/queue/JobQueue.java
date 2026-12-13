package com.relayai.execution.queue;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JobQueue {
    public record Claim(String runId, String owner) {}
    private final JdbcTemplate db;

    public JobQueue(JdbcTemplate db) { this.db = db; }

    @Transactional
    public Claim claim() {
        var candidates = db.queryForList("""
            SELECT run_id FROM jobs WHERE ready_at <= CURRENT_TIMESTAMP(6)
              AND (lease_until IS NULL OR lease_until <= CURRENT_TIMESTAMP(6))
            ORDER BY ready_at, run_id LIMIT 1 FOR UPDATE SKIP LOCKED
            """, String.class);
        if (candidates.isEmpty()) return null;
        Claim claim = new Claim(candidates.get(0), UUID.randomUUID().toString());
        db.update("UPDATE jobs SET owner=?,lease_until=TIMESTAMPADD(SECOND,45,CURRENT_TIMESTAMP(6)) WHERE run_id=?",
            claim.owner(), claim.runId());
        return claim;
    }

    public boolean owns(Claim claim) {
        return !db.queryForList("""
            SELECT run_id FROM jobs WHERE run_id=? AND owner=? AND lease_until>CURRENT_TIMESTAMP(6) FOR UPDATE
            """, String.class, claim.runId(), claim.owner()).isEmpty();
    }

    public void schedule(String run, long millis) {
        db.update("""
            INSERT INTO jobs(run_id,ready_at) VALUES (?,TIMESTAMPADD(MICROSECOND,?,CURRENT_TIMESTAMP(6))) AS scheduled
            ON DUPLICATE KEY UPDATE ready_at=scheduled.ready_at, owner=NULL, lease_until=NULL
            """, run, millis * 1000);
    }

    public void remove(String run) { db.update("DELETE FROM jobs WHERE run_id=?", run); }
}
