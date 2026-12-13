package com.relayai.workflow.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.relayai.common.exception.ApiError;
import com.relayai.common.util.Json;
import com.relayai.workflow.validation.DefinitionValidator;
import java.util.*;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkflowService implements ApplicationRunner {
    private final JdbcTemplate db;
    private final Json json;
    private final DefinitionValidator validator;

    public WorkflowService(JdbcTemplate db, Json json, DefinitionValidator validator) {
        this.db = db;
        this.json = json;
        this.validator = validator;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        for (JsonNode seed : json.fixture("seed_workflows.json").path("workflows")) {
            validator.publish(seed);
            db.update("INSERT INTO workflows(id,draft,published) VALUES (?,?,?) ON DUPLICATE KEY UPDATE id=id",
                seed.path("id").asText(), seed.toString(), seed.toString());
        }
    }

    public List<Map<String, Object>> list() {
        return db.query("SELECT id,draft,published FROM workflows ORDER BY id", (row, n) -> summary(
            row.getString("id"), json.read(row.getString("draft")), json.read(row.getString("published"))));
    }

    public Map<String, Object> get(String id) {
        return db.query("SELECT draft,published FROM workflows WHERE id=?", (row, n) -> {
            JsonNode draft = json.read(row.getString("draft"));
            JsonNode published = json.read(row.getString("published"));
            var result = new LinkedHashMap<>(summary(id, draft, published));
            result.put("definition", draft);
            return result;
        }, id).stream().findFirst().orElseThrow(() -> ApiError.missing("Workflow"));
    }

    public Map<String, Object> create(JsonNode draft) {
        String id = validator.id(draft);
        try { db.update("INSERT INTO workflows(id,draft) VALUES (?,?)", id, draft.toString()); }
        catch (DuplicateKeyException e) { throw ApiError.conflict("Workflow already exists"); }
        return summary(id, draft, json.read(null));
    }

    @Transactional
    public Map<String, Object> update(String id, JsonNode draft) {
        if (!id.equals(validator.id(draft))) throw ApiError.invalid("id_mismatch", "Definition ID must match URL");
        requireDraft(id, true);
        db.update("UPDATE workflows SET draft=? WHERE id=?", draft.toString(), id);
        return get(id);
    }

    @Transactional
    public Map<String, Object> publish(String id) {
        JsonNode draft = requireDraft(id, true);
        validator.publish(draft);
        db.update("UPDATE workflows SET published=draft WHERE id=?", id);
        return summary(id, draft, draft);
    }

    public JsonNode published(String id) {
        JsonNode definition = db.query("SELECT published FROM workflows WHERE id=?",
            (row, n) -> json.read(row.getString(1)), id).stream().findFirst().orElseThrow(() -> ApiError.missing("Workflow"));
        if (definition.isNull()) throw ApiError.conflict("Workflow has not been published");
        return definition;
    }

    private JsonNode requireDraft(String id, boolean lock) {
        return db.query("SELECT draft FROM workflows WHERE id=?" + (lock ? " FOR UPDATE" : ""),
            (row, n) -> json.read(row.getString(1)), id).stream().findFirst().orElseThrow(() -> ApiError.missing("Workflow"));
    }

    private Map<String, Object> summary(String id, JsonNode draft, JsonNode published) {
        return Map.of("id", id, "name", draft.path("name").asText(), "runnable", !published.isNull(),
            "status", draft.equals(published) ? "published" : "draft");
    }
}
