package com.relayai.workflow;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.relayai.common.exception.ApiError;
import com.relayai.common.util.Json;
import com.relayai.workflow.validation.DefinitionValidator;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DefinitionValidatorTest {
    private final Json json = new Json(new ObjectMapper());
    private final DefinitionValidator validator = new DefinitionValidator(json);

    @Test
    void officialSeedsPublishIncludingBackwardJumps() {
        for (var seed : json.fixture("seed_workflows.json").path("workflows"))
            assertDoesNotThrow(() -> validator.publish(seed));
    }

    @Test
    void rejectsUnknownTypesMissingParamsAndDanglingEdges() {
        ObjectNode seed = json.fixture("seed_workflows.json").path("workflows").get(2).deepCopy();
        ObjectNode first = (ObjectNode) seed.path("nodes").get(0);
        first.put("type", "teleport");
        assertTrue(assertThrows(ApiError.class, () -> validator.publish(seed)).getMessage().contains("unknown type"));
        first.put("type", "notify");
        ((ObjectNode) first.path("params")).remove("message");
        assertTrue(assertThrows(ApiError.class, () -> validator.publish(seed)).getMessage().contains("Missing"));
        ((ObjectNode) first.path("params")).put("message", "Example");
        first.put("next", "missing");
        assertTrue(assertThrows(ApiError.class, () -> validator.publish(seed)).getMessage().contains("nonexistent"));
    }
}
