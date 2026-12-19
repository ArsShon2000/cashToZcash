package com.cashtozcash.terminal.transaction.api;

import com.cashtozcash.terminal.transaction.service.TxEvent;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Раздаёт события операции подписчикам SSE (экран киоска). После финального события поток закрывается. */
@Component
public class TxSseHub {

    private static final long TIMEOUT_MS = 30 * 60 * 1000L;

    private final Map<UUID, List<SseEmitter>> subscribers = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID txId) {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MS);
        List<SseEmitter> list = subscribers.computeIfAbsent(txId, k -> new CopyOnWriteArrayList<>());
        list.add(emitter);
        Runnable remove = () -> list.remove(emitter);
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(e -> remove.run());
        return emitter;
    }

    @EventListener
    public void on(TxEvent e) {
        List<SseEmitter> list = subscribers.get(e.txId());
        if (list == null) {
            return;
        }
        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name(e.type())
                        .data(Map.of("type", e.type(), "state", e.state(), "payload", e.payload(), "at", e.at().toString())));
                if (e.isFinal()) {
                    emitter.complete();
                }
            } catch (IOException | IllegalStateException ex) {
                list.remove(emitter);
            }
        }
        if (e.isFinal()) {
            subscribers.remove(e.txId());
        }
    }
}
