package com.cashtozcash.terminal.cash.cim;

import com.cashtozcash.terminal.cash.CashDeviceException;
import com.cashtozcash.terminal.cash.CashEventListener;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Ручная проверка связки Java ↔ C++ без логики операции: start → купюры с пульта /panel → end или rollback.
 * {@code GET /api/dev/cim} показывает, что Java получила. Только при terminal.cash.mode=cim.
 */
@RestController
@RequestMapping("/api/dev/cim")
@ConditionalOnProperty(name = "terminal.cash.mode", havingValue = "cim")
public class DevCimController implements CashEventListener {

    private final CimCashAcceptor cash;
    private UUID session;
    private int totalKzt;
    private final List<Map<String, Object>> events = new ArrayList<>();

    public DevCimController(CimCashAcceptor cash) {
        this.cash = cash;
    }

    @PostMapping("/start")
    public synchronized Map<String, Object> start() {
        UUID id = UUID.randomUUID();
        cash.startCashIn(id, this);
        session = id;
        totalKzt = 0;
        events.clear();
        log("CASH_IN_STARTED", null);
        return state();
    }

    @PostMapping("/end")
    public synchronized Map<String, Object> end() {
        int deposited = cash.endCashIn(session);
        log("CASH_IN_END", "в кассете " + deposited + " ₸");
        return state();
    }

    @PostMapping("/rollback")
    public synchronized Map<String, Object> rollback() {
        cash.rollback(session);
        log("ROLLED_BACK", "возвращено " + totalKzt + " ₸");
        return state();
    }

    @GetMapping
    public synchronized Map<String, Object> state() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("session", session);
        m.put("totalKzt", totalKzt);
        m.put("events", List.copyOf(events));
        return m;
    }

    @Override
    public synchronized void noteAccepted(UUID txId, int denominationKzt) {
        totalKzt += denominationKzt;
        log("NOTE_ACCEPTED", denominationKzt + " ₸, всего " + totalKzt + " ₸");
    }

    @Override
    public synchronized void noteRejected(UUID txId, String reason) {
        log("NOTE_REJECTED", reason);
    }

    @Override
    public synchronized void deviceError(UUID txId, String message) {
        log("DEVICE_ERROR", message);
    }

    @ExceptionHandler(CashDeviceException.class)
    ResponseEntity<Map<String, String>> deviceFailed(CashDeviceException e) {
        log("COMMAND_FAILED", e.getMessage());
        return ResponseEntity.status(409).body(Map.of("error", e.getMessage()));
    }

    private void log(String type, String detail) {
        Map<String, Object> e = new LinkedHashMap<>();
        e.put("at", Instant.now().toString());
        e.put("type", type);
        if (detail != null) {
            e.put("detail", detail);
        }
        events.add(e);
    }
}
