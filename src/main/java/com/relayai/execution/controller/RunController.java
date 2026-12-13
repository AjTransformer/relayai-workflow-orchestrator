package com.relayai.execution.controller;

import com.relayai.execution.engine.RunEngine;
import com.relayai.trace.service.TraceService;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/runs")
public record RunController(TraceService traces, RunEngine engine) {
    @GetMapping public Object list(@RequestParam(required = false) String workflowId) { return traces.runs(workflowId); }
    @GetMapping("/{id}") public Object get(@PathVariable String id) { return traces.run(id); }
    @PostMapping("/{id}/cancel") public Object cancel(@PathVariable String id) {
        engine.cancel(id);
        return Map.of("status", "cancelled");
    }
}
