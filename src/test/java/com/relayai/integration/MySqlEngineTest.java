package com.relayai.integration;

import com.relayai.common.exception.ApiError;
import com.relayai.common.util.Json;
import com.relayai.execution.engine.RunEngine;
import com.relayai.execution.queue.JobQueue;
import com.relayai.node.NodeExecutorRegistry;
import com.relayai.trace.service.TraceService;
import com.relayai.trigger.service.TriggerService;
import com.relayai.workflow.service.WorkflowService;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("test")
@EnabledIfEnvironmentVariable(named = "RELAY_TEST_DB_URL", matches = ".+")
class MySqlEngineTest {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry config) {
        config.add("spring.datasource.url", () -> System.getenv("RELAY_TEST_DB_URL"));
        config.add("spring.datasource.username", () -> System.getenv().getOrDefault("RELAY_TEST_DB_USER", "relay"));
        config.add("spring.datasource.password", () -> System.getenv().getOrDefault("RELAY_TEST_DB_PASSWORD", ""));
    }

    @Autowired Json json;
    @Autowired WorkflowService workflows;
    @Autowired TriggerService triggers;
    @Autowired JobQueue queue;
    @Autowired RunEngine engine;
    @Autowired NodeExecutorRegistry executors;
    @Autowired TraceService traces;
    @Autowired JdbcTemplate db;

    @Test
    void concurrentClaimsAndExpiredOwnerPreserveIdempotencyAndSnapshot() throws Exception {
        String id = workflow("""
            [{"id":"n1","type":"delay","params":{"seconds":0},"next":"n2"},
             {"id":"n2","type":"delay","params":{"seconds":0}}]
            """);
        String runId = triggers.start(id, json.read("{}"), false, null);
        var updated = ((com.fasterxml.jackson.databind.node.ObjectNode) workflows.get(id).get("definition")).deepCopy();
        updated.putObject("limits").put("max_steps", 1);
        workflows.update(id, updated);
        workflows.publish(id);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        JobQueue.Claim claim;
        try {
            var a = pool.submit(queue::claim);
            var b = pool.submit(queue::claim);
            var claims = java.util.stream.Stream.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS))
                .filter(java.util.Objects::nonNull).toList();
            assertEquals(1, claims.size());
            claim = claims.get(0);
        } finally { pool.shutdownNow(); }

        var interrupted = engine.prepare(claim);
        assertEquals(runId, interrupted.claim().runId());
        db.update("UPDATE jobs SET lease_until=TIMESTAMPADD(SECOND,-1,CURRENT_TIMESTAMP(6)) WHERE run_id=?", runId);
        var resumed = engine.prepare(queue.claim());
        assertEquals(interrupted.key(), resumed.key());
        assertEquals(2, resumed.attempt());

        complete(interrupted);
        assertEquals("running", traces.run(runId).get("status"));
        complete(resumed);
        var next = engine.prepare(queue.claim());
        assertNotEquals(resumed.key(), next.key());
        complete(next);
        assertEquals("succeeded", traces.run(runId).get("status"));
    }

    @Test
    void sensitiveNodeCannotDispatchWithoutApprovalAndRejectionIsTerminal() {
        String action = """
            {"id":"n2","type":"order_action","params":{"order_id":"ord_2002","action":"refund"}}
            """;
        String denied = triggers.start(workflow("[" + action.replace("n2", "n1") + "]"), json.read("{}"), false, null);
        assertNull(engine.prepare(queue.claim()));
        assertTrue(traces.run(denied).get("reason").toString().contains("human approval"));

        String gated = triggers.start(workflow("""
            [{"id":"n1","type":"approval","params":{"message":"Review refund"},"next":"n2"},%s]
            """.formatted(action)), json.read("{}"), false, null);
        complete(engine.prepare(queue.claim()));
        String approval = db.queryForObject("SELECT id FROM approvals WHERE run_id=?", String.class, gated);
        engine.decide(approval, false);
        assertThrows(ApiError.class, () -> engine.decide(approval, true));
        assertEquals("cancelled", traces.run(gated).get("status"));
        assertNull(queue.claim());
    }

    private String workflow(String nodes) {
        String id = "test_" + UUID.randomUUID();
        workflows.create(json.read("""
            {"id":"%s","name":"Integration test","entry":"n1","trigger":{"type":"manual"},
             "limits":{"max_steps":10},"nodes":%s}
            """.formatted(id, nodes)));
        workflows.publish(id);
        return id;
    }

    private void complete(RunEngine.Work work) {
        engine.checkpoint(work, executors.get(work.type()).execute(work.params(), work.key()), null);
    }
}
