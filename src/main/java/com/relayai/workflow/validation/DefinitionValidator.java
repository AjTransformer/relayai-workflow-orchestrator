package com.relayai.workflow.validation;

import com.fasterxml.jackson.databind.JsonNode;
import com.networknt.schema.*;
import com.relayai.common.exception.ApiError;
import com.relayai.common.util.Json;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
public class DefinitionValidator {
    private final Map<String, JsonNode> catalog = new HashMap<>();
    private final JsonSchemaFactory schemas = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);

    public DefinitionValidator(Json json) {
        json.fixture("node_catalog.json").path("nodes").forEach(node -> catalog.put(node.path("type").asText(), node));
    }

    public boolean requiresApproval(String type) { return catalog.get(type).path("requires_approval").asBoolean(); }

    public JsonSchema schema(JsonNode definition) {
        // The capstone schemas are self-contained. Disable external schema fetches by
        // rejecting external reference and dialect identifiers before compilation.
        validateSchemaReferences(definition);
        return schemas.getSchema(definition);
    }

    private void validateSchemaReferences(JsonNode node) {
        if (node.isObject()) node.fields().forEachRemaining(field -> {
            if (Set.of("$ref", "$dynamicRef", "$recursiveRef").contains(field.getKey()) &&
                    !field.getValue().asText().startsWith("#"))
                throw new IllegalArgumentException("Only local schema references are supported");
            if ("$schema".equals(field.getKey()) &&
                    !"https://json-schema.org/draft/2020-12/schema".equals(field.getValue().asText()))
                throw new IllegalArgumentException("Use JSON Schema draft 2020-12");
            validateSchemaReferences(field.getValue());
        });
        if (node.isArray()) node.forEach(this::validateSchemaReferences);
    }

    public String id(JsonNode definition) {
        String id = definition.path("id").asText();
        require(id.matches("[A-Za-z0-9_][A-Za-z0-9_-]{0,99}"), "invalid_id", "Invalid workflow ID");
        require(definition.path("name").isTextual() && !definition.path("name").asText().isBlank(),
                "invalid_name", "Workflow name is required");
        return id;
    }

    public void publish(JsonNode definition) {
        id(definition);
        JsonNode trigger = definition.path("trigger");
        String triggerType = trigger.path("type").asText();
        require(Set.of("manual", "webhook").contains(triggerType), "invalid_trigger", "Use a manual or webhook trigger");
        if ("webhook".equals(triggerType))
            require(trigger.path("secret").isTextual() && !trigger.path("secret").asText().isBlank(),
                    "invalid_trigger", "Webhook secret is required");
        JsonNode cap = definition.path("limits").path("max_steps");
        require(cap.isIntegralNumber() && cap.canConvertToInt() && cap.intValue() > 0 && cap.intValue() <= 10000,
                "invalid_limits", "max_steps must be an integer between 1 and 10000");
        JsonNode nodes = definition.path("nodes");
        require(nodes.isArray() && !nodes.isEmpty(), "invalid_nodes", "At least one node is required");
        Set<String> ids = new HashSet<>();
        for (JsonNode node : nodes) {
            String nodeId = node.path("id").asText();
            require(nodeId.matches("[A-Za-z0-9_][A-Za-z0-9_-]{0,99}") && ids.add(nodeId),
                    "invalid_node_id", "Invalid or duplicate node ID: " + nodeId);
        }
        require(ids.contains(definition.path("entry").asText()), "invalid_entry", "Entry references a nonexistent node");
        for (JsonNode node : nodes) validateNode(node, ids);
    }

    private void validateNode(JsonNode node, Set<String> ids) {
        String type = node.path("type").asText();
        String label = "Node '" + node.path("id").asText() + "'";
        JsonNode spec = catalog.get(type);
        require(spec != null, "invalid_node_type", label + " has unknown type '" + type + "'");
        JsonNode params = node.path("params");
        require(params.isObject(), "invalid_params", label + " requires a params object");
        spec.path("params").fields().forEachRemaining(field -> {
            JsonNode rule = field.getValue();
            JsonNode value = params.path(field.getKey());
            String param = label + " parameter '" + field.getKey() + "'";
            require(!rule.path("required").asBoolean() || !value.isMissingNode(), "missing_required_param", "Missing " + param);
            if (value.isMissingNode()) return;
            boolean matches = switch (rule.path("type").asText()) {
                case "string" -> value.isTextual();
                case "object" -> value.isObject();
                case "number" -> value.isNumber();
                default -> false;
            };
            require(matches, "invalid_param_type", param + " must be " + rule.path("type").asText());
            JsonNode choices = rule.path("enum");
            if (choices.isArray()) {
                boolean found = false;
                for (JsonNode choice : choices) found |= choice.equals(value);
                require(found, "invalid_param_value", param + " is not in " + choices);
            }
        });
        for (String edge : List.of("next", "on_true", "on_false")) {
            JsonNode target = node.path(edge);
            boolean allowed = "condition".equals(type) ? !"next".equals(edge) : "next".equals(edge);
            if (!allowed && !target.isMissingNode() && !target.isNull())
                throw ApiError.invalid("invalid_edge", label + " cannot use " + edge);
            if (allowed && !target.isMissingNode() && !target.isNull())
                require(target.isTextual() && ids.contains(target.asText()), "invalid_edge",
                        label + " " + edge + " references a nonexistent node");
        }
        if ("delay".equals(type))
            require(params.path("seconds").asDouble() >= 0 && params.path("seconds").asDouble() <= 86400,
                    "invalid_delay", label + " seconds must be between 0 and 86400");
        if ("ai".equals(type)) {
            try { schema(params.path("output_schema")).validate(com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode()); }
            catch (RuntimeException e) { throw ApiError.invalid("invalid_schema", label + ": " + e.getMessage()); }
        }
    }

    private void require(boolean valid, String code, String message) {
        if (!valid) throw ApiError.invalid(code, message);
    }
}
