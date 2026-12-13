package com.relayai.trace.service;

import com.relayai.common.exception.ApiError;
import com.relayai.common.util.Json;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TraceService {
    private final JdbcTemplate db;
    private final Json json;

    public TraceService(JdbcTemplate db, Json json) {
        this.db = db;
        this.json = json;
    }

    public List<Map<String, Object>> runs(String workflow) {
        String select = "SELECT id AS run_id,workflow_id,status,reason,started_at,finished_at FROM runs";
        String order = " ORDER BY started_at DESC LIMIT 200";
        return workflow == null ? db.queryForList(select + order) :
            db.queryForList(select + " WHERE workflow_id=?" + order, workflow);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> run(String id) {
        var matching = db.queryForList("""
            SELECT id AS run_id,workflow_id,status,reason,node_id,started_at,finished_at FROM runs WHERE id=?
            """, id);
        if (matching.isEmpty()) throw ApiError.missing("Run");
        var run = matching.get(0);
        var steps = db.queryForList("""
            SELECT visit,attempt,node_id,type,status,input,output,reason,started_at,duration_ms
            FROM steps WHERE run_id=? ORDER BY visit,attempt
            """, id);
        var calls = db.queryForList("""
            SELECT visit,attempt,invocation,prompt_tokens,completion_tokens,validation_error
            FROM ai_invocations WHERE run_id=? ORDER BY visit,attempt,invocation
            """, id);
        for (var step : steps) {
            step.put("step_instance_id", id + ":" + step.get("visit"));
            step.put("input", json.read((String) step.get("input")));
            var output = json.read((String) step.get("output"));
            step.put("output", output);
            if (output.has("approval_id")) step.put("approval_id", output.path("approval_id").asText());
            if ("ai".equals(step.get("type"))) {
                var invocations = calls.stream().filter(call -> call.get("visit").equals(step.get("visit")) &&
                    call.get("attempt").equals(step.get("attempt"))).toList();
                step.put("ai_invocations", invocations);
                step.put("total_tokens", invocations.stream().mapToInt(call ->
                    ((Number) call.get("prompt_tokens")).intValue() + ((Number) call.get("completion_tokens")).intValue()).sum());
            }
        }
        run.put("steps", steps);
        return run;
    }
}
