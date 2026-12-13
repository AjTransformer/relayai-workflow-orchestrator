package com.relayai.approval.controller;

import com.relayai.common.exception.ApiError;
import com.relayai.execution.engine.RunEngine;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/approvals")
public record ApprovalController(JdbcTemplate db, RunEngine engine) {
    @GetMapping
    public Object list(@RequestParam(defaultValue = "pending") String status) {
        if (!Set.of("pending", "approved", "rejected", "cancelled").contains(status))
            throw ApiError.invalid("invalid_status", "Unknown approval status");
        return db.queryForList("""
            SELECT id,run_id,visit,message,status,decided_by,decided_at
            FROM approvals WHERE status=? ORDER BY decided_at,id LIMIT 200
            """, status);
    }

    @PostMapping("/{id}/approve") public Object approve(@PathVariable String id) {
        engine.decide(id, true);
        return Map.of("status", "approved");
    }

    @PostMapping("/{id}/reject") public Object reject(@PathVariable String id) {
        engine.decide(id, false);
        return Map.of("status", "rejected");
    }
}
