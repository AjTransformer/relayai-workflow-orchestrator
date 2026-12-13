package com.relayai.workflow.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.relayai.workflow.service.WorkflowService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/workflows")
public record WorkflowController(WorkflowService workflows) {
    @GetMapping public Object list() { return workflows.list(); }
    @GetMapping("/{id}") public Object get(@PathVariable String id) { return workflows.get(id); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public Object create(@RequestBody JsonNode body) { return workflows.create(body); }
    @PutMapping("/{id}") public Object update(@PathVariable String id, @RequestBody JsonNode body) { return workflows.update(id, body); }
    @PostMapping("/{id}/publish") public Object publish(@PathVariable String id) { return workflows.publish(id); }
}
