package com.cashtozcash.terminal.cash.mock;

import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Пульт для режима mock (без C++): {@code POST /api/dev/cash/{txId}/insert {"denomination":5000}}, {@code /fake}, {@code /jam}.
 * В режиме cim купюры вставляются на настоящем пульте /panel.
 */
@RestController
@RequestMapping("/api/dev/cash/{txId}")
@ConditionalOnProperty(name = "terminal.cash.mode", havingValue = "mock", matchIfMissing = true)
public class DevCashController {

    private final MockCashAcceptor cash;

    public DevCashController(MockCashAcceptor cash) {
        this.cash = cash;
    }

    public record InsertRequest(int denomination) {}

    @PostMapping("/insert")
    public Map<String, Object> insert(@PathVariable UUID txId, @RequestBody InsertRequest req) {
        cash.insert(txId, req.denomination());
        return Map.of("ok", true);
    }

    @PostMapping("/fake")
    public Map<String, Object> fake(@PathVariable UUID txId) {
        cash.insertCounterfeit(txId);
        return Map.of("ok", true);
    }

    @PostMapping("/jam")
    public Map<String, Object> jam(@PathVariable UUID txId) {
        cash.jam(txId);
        return Map.of("ok", true);
    }
}
