package org.opsli.modulars.system.inbox;

import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Only signal invalidation. Fetching any content requires a new authenticated request. */
@Component
public class InboxStreams {
    private final ConcurrentHashMap<SseEmitter, InboxService.Owner> clients = new ConcurrentHashMap<>();
    private final java.util.concurrent.ScheduledExecutorService timer =
            Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("inbox-heartbeat").factory());
    private final java.util.concurrent.ExecutorService writers = Executors.newVirtualThreadPerTaskExecutor();

    public InboxStreams() {
        timer.scheduleWithFixedDelay(() -> clients.keySet().forEach(client ->
                writers.execute(() -> send(client, "heartbeat"))), 20, 20, TimeUnit.SECONDS);
    }

    SseEmitter subscribe(InboxService.Owner owner) {
        var emitter = new SseEmitter(300_000L);
        Runnable cleanup = () -> clients.remove(emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(error -> cleanup.run());
        clients.put(emitter, owner);
        send(emitter, "ready");
        return emitter;
    }

    void changed(String tenant, Set<String> recipients) {
        Runnable signal = () -> clients.forEach((client, owner) -> {
            if (tenant.equals(owner.tenant()) && recipients.contains(owner.recipient())) {
                writers.execute(() -> send(client, "changed"));
            }
        });
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { signal.run(); }
            });
        } else {
            signal.run();
        }
    }

    private void send(SseEmitter client, String event) {
        try {
            client.send(SseEmitter.event().name(event).data("1"));
        } catch (IOException | IllegalStateException disconnected) {
            clients.remove(client);
        }
    }

    @PreDestroy
    public void close() {
        timer.shutdownNow();
        clients.keySet().forEach(SseEmitter::complete);
        writers.shutdownNow();
    }
}
