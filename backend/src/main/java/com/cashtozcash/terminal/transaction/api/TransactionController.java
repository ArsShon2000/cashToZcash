package com.cashtozcash.terminal.transaction.api;

import com.cashtozcash.terminal.rate.RateService;
import com.cashtozcash.terminal.transaction.persistence.TransactionEntity;
import com.cashtozcash.terminal.transaction.persistence.TransactionEventEntity;
import com.cashtozcash.terminal.transaction.service.TransactionService;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * API киоска.
 * <ul>
 *   <li>{@code POST /api/tx {"address":"utest1…"}} — начать операцию, открывается приём купюр</li>
 *   <li>{@code GET /api/tx/active} — открытая операция или 204 (киоск восстанавливает её после перезагрузки)</li>
 *   <li>{@code GET /api/tx/{id}} — состояние</li>
 *   <li>{@code GET /api/tx/{id}/events} — поток событий (SSE)</li>
 *   <li>{@code POST /api/tx/{id}/confirm} — подтвердить: купюры в кассету, отправка ZEC</li>
 *   <li>{@code POST /api/tx/{id}/cancel} — отменить: купюры возвращаются</li>
 *   <li>{@code POST /api/tx/{id}/touch} — клиент ещё здесь: отложить закрытие по бездействию</li>
 *   <li>{@code GET /api/tx/{id}/timeline} — шаги операции с задержками (для исследования скорости)</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/tx")
public class TransactionController {

    private final TransactionService service;
    private final RateService rates;
    private final TxSseHub hub;

    public TransactionController(TransactionService service, RateService rates, TxSseHub hub) {
        this.service = service;
        this.rates = rates;
        this.hub = hub;
    }

    public record CreateRequest(String address) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TxView create(@RequestBody CreateRequest req) {
        return view(service.create(req.address()));
    }

    @GetMapping("/active")
    public ResponseEntity<TxView> active() {
        return service.active().map(t -> ResponseEntity.ok(view(t))).orElse(ResponseEntity.noContent().build());
    }

    @GetMapping("/{id}")
    public TxView get(@PathVariable UUID id) {
        return view(service.get(id));
    }

    @PostMapping("/{id}/confirm")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public TxView confirm(@PathVariable UUID id) {
        return view(service.confirm(id));
    }

    @PostMapping("/{id}/cancel")
    public TxView cancel(@PathVariable UUID id) {
        return view(service.cancel(id));
    }

    /** Клиент касается экрана: операция не закроется по бездействию ещё {@code terminal.idle.timeout}. */
    @PostMapping("/{id}/touch")
    public TxView touch(@PathVariable UUID id) {
        return view(service.touch(id));
    }

    private TxView view(TransactionEntity t) {
        return TxView.of(t, rates, service.idleSecondsLeft(t), service.idle().warning().toSeconds(), service.limit(t));
    }

    @GetMapping(path = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@PathVariable UUID id) throws IOException {
        TxView snapshot = view(service.get(id));
        SseEmitter emitter = hub.subscribe(id);
        emitter.send(SseEmitter.event().name("SNAPSHOT").data(snapshot));
        return emitter;
    }

    @GetMapping("/{id}/timeline")
    public List<Map<String, Object>> timeline(@PathVariable UUID id) {
        List<TransactionEventEntity> list = service.events(id);
        List<Map<String, Object>> out = new ArrayList<>();
        Instant start = list.isEmpty() ? null : list.get(0).getCreatedAt();
        Instant prev = start;
        for (TransactionEventEntity e : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", e.getType());
            m.put("state", e.getToState());
            m.put("at", e.getCreatedAt().toString());
            m.put("msFromStart", Duration.between(start, e.getCreatedAt()).toMillis());
            m.put("msFromPrevious", Duration.between(prev, e.getCreatedAt()).toMillis());
            m.put("payload", e.getPayload());
            out.add(m);
            prev = e.getCreatedAt();
        }
        return out;
    }
}
