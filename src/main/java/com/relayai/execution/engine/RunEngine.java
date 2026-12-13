package com.relayai.execution.engine;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.relayai.common.exception.ApiError;
import com.relayai.common.util.Json;
import com.relayai.execution.queue.JobQueue;
import com.relayai.execution.queue.JobQueue.Claim;
import com.relayai.execution.template.TemplateResolver;
import com.relayai.node.NodeExecutor.*;
import com.relayai.security.guardrail.ApprovalGuard;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RunEngine {
    public record Work(Claim claim, int visit, int attempt, JsonNode node, JsonNode params) {
        public String type() { return node.path("type").asText(); }
        public String key() { return claim.runId() + ":" + node.path("id").asText() + ":" + visit; }
    }
    private record Run(String status, int visit, String nodeId, JsonNode definition, JsonNode input) {}
    private record Step(int attempt, String status) {}
    private static final Set<String> TERMINAL = Set.of("succeeded", "failed", "cancelled");
    private final JdbcTemplate db;
    private final Json json;
    private final JobQueue queue;
    private final TemplateResolver templates;
    private final ApprovalGuard guard;

    public RunEngine(JdbcTemplate db, Json json, JobQueue queue, TemplateResolver templates, ApprovalGuard guard) {
        this.db = db;
        this.json = json;
        this.queue = queue;
        this.templates = templates;
        this.guard = guard;
    }

    @Transactional
    public Work prepare(Claim claim) {
        String id = claim.runId();
        Run run = lock(id);
        if (!queue.owns(claim)) return null;
        if (run.visit() > run.definition().path("limits").path("max_steps").asInt()) {
            finish(id, "failed", "max_steps cap exceeded");
            return null;
        }
        JsonNode node = node(run);
        var previous = db.query("SELECT attempt,status FROM steps WHERE run_id=? AND visit=? ORDER BY attempt DESC LIMIT 1",
            (row, n) -> new Step(row.getInt(1), row.getString(2)), id, run.visit());
        Step last = previous.isEmpty() ? new Step(0, "") : previous.get(0);
        if ("sleeping".equals(last.status())) {
            var work = new Work(claim, run.visit(), last.attempt(), node, null);
            complete(work, "succeeded", json.value(Map.of()), null);
            advance(id, node, "next", run.visit());
            return null;
        }
        if ("running".equals(last.status())) {
            complete(new Work(claim, run.visit(), last.attempt(), node, null), "interrupted", null, "Worker lease expired");
        }
        int attempt = last.attempt() + 1;
        String type = node.path("type").asText();
        db.update("INSERT INTO steps(run_id,visit,attempt,node_id,type,status) VALUES (?,?,?,?,?,'running')",
            id, run.visit(), attempt, run.nodeId(), type);
        db.update("UPDATE runs SET status='running' WHERE id=?", id);
        try {
            guard.check(type, id, run.visit());
            ObjectNode scope = json.mapper().createObjectNode();
            scope.putObject("trigger").set("body", run.input());
            ObjectNode outputs = scope.putObject("nodes");
            db.query("SELECT node_id,output FROM steps WHERE run_id=? AND status='succeeded' AND visit<? ORDER BY visit",
                row -> { outputs.putObject(row.getString(1)).set("output", json.read(row.getString(2))); }, id, run.visit());
            JsonNode params = templates.resolve(type.equals("ai") ? ((ObjectNode) node.path("params").deepCopy()).without("output_schema") : node.path("params"), scope);
            if (type.equals("ai")) ((ObjectNode) params).set("output_schema", node.path("params").path("output_schema"));
            db.update("UPDATE steps SET input=? WHERE run_id=? AND visit=? AND attempt=?",
                traceInput(type, params).toString(), id, run.visit(), attempt);
            return new Work(claim, run.visit(), attempt, node, params);
        } catch (IllegalArgumentException e) {
            complete(new Work(claim, run.visit(), attempt, node, null), "failed", null, e.getMessage());
            finish(id, "failed", e.getMessage());
            return null;
        }
    }

    @Transactional
    public void checkpoint(Work work, Result result, Failure error) {
        String id = work.claim().runId();
        Run run = lock(id);
        if (!queue.owns(work.claim()) || run.visit() != work.visit()) return;
        saveInvocations(work, error == null ? result.invocations() : error.invocations());
        if (error != null) {
            complete(work, "failed", null, error.getMessage());
            if (error.retryable() && work.attempt() < 3) queue.schedule(id, 500L << (work.attempt() - 1));
            else finish(id, "failed", error.getMessage());
            return;
        }
        if (result.approval()) {
            String approval = "apr_" + UUID.randomUUID();
            db.update("INSERT INTO approvals(id,run_id,visit,attempt,message,status) VALUES (?,?,?,?,?,'pending')",
                approval, id, work.visit(), work.attempt(), work.params().path("message").asText());
            complete(work, "waiting", json.value(Map.of("approval_id", approval)), null);
            db.update("UPDATE runs SET status='waiting_approval' WHERE id=?", id);
            queue.remove(id);
        } else if (result.delayMs() > 0) {
            complete(work, "sleeping", null, null);
            queue.schedule(id, result.delayMs());
        } else {
            complete(work, "succeeded", result.output(), null);
            advance(id, work.node(), result.branch(), work.visit());
        }
    }

    @Transactional
    public void decide(String approvalId, boolean approved) {
        String id = db.queryForList("SELECT run_id FROM approvals WHERE id=?", String.class, approvalId)
            .stream().findFirst().orElseThrow(() -> ApiError.missing("Approval"));
        Run run = lock(id);
        if (!"waiting_approval".equals(run.status())) throw ApiError.conflict("Approval is no longer pending");
        String decision = approved ? "approved" : "rejected";
        int changed = db.update("""
            UPDATE approvals SET status=?,decided_by='demo-operator',decided_at=CURRENT_TIMESTAMP(6)
            WHERE id=? AND status='pending' AND visit=?
            """, decision, approvalId, run.visit());
        if (changed == 0) throw ApiError.conflict("Approval is no longer pending");
        db.update("""
            UPDATE steps s JOIN approvals a ON a.run_id=s.run_id AND a.visit=s.visit AND a.attempt=s.attempt
            SET s.status=?,s.output=?,s.duration_ms=TIMESTAMPDIFF(MICROSECOND,s.started_at,CURRENT_TIMESTAMP(6)) DIV 1000
            WHERE a.id=?
            """, approved ? "succeeded" : "cancelled",
            json.value(Map.of("decision", decision, "decided_by", "demo-operator", "approval_id", approvalId)).toString(), approvalId);
        if (approved) advance(id, node(run), "next", run.visit());
        else finish(id, "cancelled", "Approval rejected");
    }

    @Transactional
    public void cancel(String id) {
        Run run = lock(id);
        if (TERMINAL.contains(run.status())) throw ApiError.conflict("Run is already terminal");
        db.update("""
            UPDATE approvals SET status='cancelled',decided_by='demo-operator',decided_at=CURRENT_TIMESTAMP(6)
            WHERE run_id=? AND status='pending'
            """, id);
        // An in-flight call may finish, but cancellation removes the job and fences its result.
        db.update("""
            UPDATE steps SET status='cancelled',
                duration_ms=TIMESTAMPDIFF(MICROSECOND,started_at,CURRENT_TIMESTAMP(6)) DIV 1000
            WHERE run_id=? AND status IN ('waiting','sleeping','running')
            """, id);
        finish(id, "cancelled", "Cancelled by operator");
    }

    private Run lock(String id) {
        return db.query("SELECT status,visit,node_id,definition,input FROM runs WHERE id=? FOR UPDATE",
            (row, n) -> new Run(row.getString(1), row.getInt(2), row.getString(3),
                json.read(row.getString(4)), json.read(row.getString(5))), id)
            .stream().findFirst().orElseThrow(() -> ApiError.missing("Run"));
    }

    private JsonNode node(Run run) {
        for (JsonNode node : run.definition().path("nodes"))
            if (run.nodeId().equals(node.path("id").asText())) return node;
        throw new IllegalStateException("Snapshot is missing current node");
    }

    private JsonNode traceInput(String type, JsonNode params) {
        ObjectNode safe = (ObjectNode) params.deepCopy();
        if ("ai".equals(type)) safe.remove("prompt");
        if ("http_request".equals(type)) safe.remove("headers");
        return safe;
    }

    private void advance(String id, JsonNode node, String branch, int visit) {
        String next = json.optional(node.path(branch));
        if (next == null) {
            finish(id, "succeeded", null);
        } else {
            db.update("UPDATE runs SET node_id=?,visit=?,status='queued' WHERE id=?", next, visit + 1, id);
            queue.schedule(id, 0);
        }
    }

    private void finish(String id, String status, String reason) {
        db.update("UPDATE runs SET status=?,reason=?,finished_at=CURRENT_TIMESTAMP(6) WHERE id=?", status, limit(reason), id);
        queue.remove(id);
    }

    private void complete(Work work, String status, JsonNode output, String reason) {
        db.update("""
            UPDATE steps SET status=?,output=?,reason=?,duration_ms=TIMESTAMPDIFF(MICROSECOND,started_at,CURRENT_TIMESTAMP(6)) DIV 1000
            WHERE run_id=? AND visit=? AND attempt=?
            """, status, output == null ? null : output.toString(), limit(reason),
            work.claim().runId(), work.visit(), work.attempt());
    }

    private void saveInvocations(Work work, List<Invocation> invocations) {
        int index = 0;
        for (Invocation call : invocations)
            db.update("INSERT INTO ai_invocations VALUES (?,?,?,?,?,?,?)", work.claim().runId(), work.visit(),
                work.attempt(), ++index, call.promptTokens(), call.completionTokens(), limit(call.validationError()));
    }

    private String limit(String value) {
        return value == null || value.length() <= 1024 ? value : value.substring(0, 1024);
    }
}
