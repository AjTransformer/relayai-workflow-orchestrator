package com.relayai.trigger.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.relayai.trigger.service.TriggerService;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@ResponseStatus(HttpStatus.ACCEPTED)
public record TriggerController(TriggerService triggers) {
    @PostMapping("/workflows/{id}/trigger")
    public Object manual(@PathVariable String id, @RequestBody JsonNode body) {
        return Map.of("run_id", triggers.start(id, body.path("input"), false, null));
    }

    @PostMapping("/hooks/{id}")
    public Object webhook(@PathVariable String id, @RequestBody JsonNode body,
                          @RequestHeader(name = "X-Relay-Secret", required = false) String secret) {
        return Map.of("run_id", triggers.start(id, body, true, secret));
    }
}
