package com.relayai.execution;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.relayai.common.util.Json;
import com.relayai.execution.template.TemplateResolver;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TemplateResolverTest {
    private final Json json = new Json(new ObjectMapper());
    private final TemplateResolver resolver = new TemplateResolver();

    @Test
    void resolvesNestedInputsWithoutExpandingInjectedTemplates() {
        var scope = json.read("""
            {"trigger":{"body":{"amount":250,"message":"$5 {{nodes.secret.output}}"}}}
            """);
        var input = json.read("""
            {"items":["Total: ${{trigger.body.amount}}", "{{trigger.body.message}}", false]}
            """);
        assertEquals(json.read("""
            {"items":["Total: $250", "$5 {{nodes.secret.output}}", false]}
            """), resolver.resolve(input, scope));
        assertThrows(IllegalArgumentException.class,
            () -> resolver.resolve(json.value("{{trigger.body.missing}}"), scope));
    }
}
