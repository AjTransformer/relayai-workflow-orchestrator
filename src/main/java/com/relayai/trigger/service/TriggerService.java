package com.relayai.trigger.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.relayai.common.exception.ApiError;
import com.relayai.security.webhook.ApiAuthentication;
import com.relayai.workflow.service.WorkflowService;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TriggerService {
    private final JdbcTemplate db;
    private final WorkflowService workflows;

    public TriggerService(JdbcTemplate db, WorkflowService workflows) {
        this.db = db;
        this.workflows = workflows;
    }
    @Transactional
    public String start(String workflowId, JsonNode input, boolean webhook, String secret) {
        JsonNode description = input.path("description");
        boolean checkExpense = "wf_expense_approval".equals(workflowId)
            && description.isTextual() && !description.textValue().isBlank();
        if (checkExpense) {
            // Serialize expense submissions before the transaction reads the active runs.
            db.queryForList("SELECT id FROM workflows WHERE id = ? FOR UPDATE", String.class, workflowId);
        }
        JsonNode definition = workflows.published(workflowId);
        JsonNode trigger = definition.path("trigger");
        if (webhook && (!"webhook".equals(trigger.path("type").asText()) ||
                !ApiAuthentication.matches(trigger.path("secret").asText(), secret)))
            throw new ApiError(403, "invalid_webhook_secret", "Invalid webhook secret");
        if (!input.isObject()) throw ApiError.invalid("invalid_input", "Trigger input must be a JSON object");
        if (checkExpense && !db.queryForList("""
                SELECT id FROM runs
                WHERE workflow_id = ? AND status IN ('queued', 'running', 'waiting_approval')
                  AND JSON_TYPE(JSON_EXTRACT(input, '$.description')) = 'STRING'
                  AND LOWER(TRIM(JSON_UNQUOTE(JSON_EXTRACT(input, '$.description')))) = LOWER(TRIM(?))
                LIMIT 1
                """, String.class, workflowId, description.textValue()).isEmpty()) {
            throw ApiError.conflict("An expense with this description is already active. Resolve or cancel it before submitting again.");
        }
        String id = "run_" + UUID.randomUUID();
        db.update("INSERT INTO runs(id,workflow_id,definition,input,status,node_id) VALUES (?,?,?,?,'queued',?)",
            id, workflowId, definition.toString(), input.toString(), definition.path("entry").asText());
        db.update("INSERT INTO jobs(run_id) VALUES (?)", id);
        return id;
    }
}
