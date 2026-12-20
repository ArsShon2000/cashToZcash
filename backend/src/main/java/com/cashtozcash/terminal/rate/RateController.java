package com.cashtozcash.terminal.rate;

import com.cashtozcash.terminal.transaction.service.PayoutCapacity;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/rate} — курс, откуда он, комиссия и лимит для экранов киоска.
 * {@code maxAmountKzt} — лимит следующей операции с учётом баланса кошелька; {@code accepting=false} — киоск
 * не начинает операцию и показывает {@code reason}.
 */
@RestController
public class RateController {

    private final RateService rates;
    private final PayoutCapacity capacity;

    public RateController(RateService rates, PayoutCapacity capacity) {
        this.rates = rates;
        this.capacity = capacity;
    }

    @GetMapping("/api/rate")
    public Map<String, Object> rate() {
        Rate r = rates.current();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kztPerZec", r.kztPerZec());
        m.put("source", r.source());
        m.put("updatedAt", r.updatedAt());
        m.put("fixed", r.fallback());
        m.put("feePercent", rates.feePercent());
        PayoutCapacity.Status can = capacity.status();
        m.put("maxAmountKzt", can.accepting() ? can.maxAmountKzt() : rates.maxAmountKzt());
        m.put("configMaxAmountKzt", rates.maxAmountKzt());
        m.put("accepting", can.accepting());
        m.put("reason", can.reason());
        return m;
    }
}
