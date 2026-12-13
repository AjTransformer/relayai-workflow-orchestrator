package com.relayai.execution.worker;

import com.relayai.execution.engine.RunEngine;
import com.relayai.execution.queue.JobQueue;
import com.relayai.node.NodeExecutor.*;
import com.relayai.node.NodeExecutorRegistry;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public record RunWorker(JobQueue queue, RunEngine engine, NodeExecutorRegistry executors) {
    @Scheduled(fixedDelayString = "${relay.worker.poll-ms:150}")
    public void poll() {
        var claim = queue.claim();
        if (claim == null) return;
        var work = engine.prepare(claim);
        if (work == null) return;
        Result result = null;
        Failure error = null;
        try {
            result = executors.get(work.type()).execute(work.params(), work.key());
        } catch (Failure e) {
            error = e;
        } catch (IllegalArgumentException e) {
            error = new Failure(e.getMessage(), false);
        } catch (RuntimeException e) {
            LoggerFactory.getLogger(RunWorker.class).error("Executor failed: {}", e.getClass().getSimpleName());
            error = new Failure("Unexpected executor failure", false);
        }
        engine.checkpoint(work, result, error);
    }
}
