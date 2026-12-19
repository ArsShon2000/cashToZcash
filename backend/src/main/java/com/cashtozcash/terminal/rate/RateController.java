package com.cashtozcash.terminal.rate;

import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/rate} — курс, откуда он, комиссия и лимит для экранов киоска. */
@RestController
public class RateController {

    private final RateService rates;

    public RateController(RateService rates) {
        this.rates = rates;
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
        m.put("maxAmountKzt", rates.maxAmountKzt());
        return m;
    }
}
