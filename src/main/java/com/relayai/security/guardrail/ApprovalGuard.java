package com.relayai.security.guardrail;

import com.relayai.workflow.validation.DefinitionValidator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public record ApprovalGuard(DefinitionValidator validator, JdbcTemplate db) {
    public void check(String type, String runId, int visit) {
        if (validator.requiresApproval(type) && db.queryForList("""
                SELECT id FROM approvals WHERE run_id=? AND status='approved' AND visit<?
                """, String.class, runId, visit).isEmpty())
            throw new IllegalArgumentException("Sensitive action requires an earlier human approval");
    }
}
