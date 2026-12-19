package com.cashtozcash.terminal.rate;

import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** {@code GET /api/rate} — курс и лимит для экрана киоска. */
@RestController
public class RateController {

    private final RateService rates;

    public RateController(RateService rates) {
        this.rates = rates;
    }

    @GetMapping("/api/rate")
    public Map<String, Object> rate() {
        return Map.of("kztPerZec", rates.kztPerZec(), "maxAmountKzt", rates.maxAmountKzt(), "fixed", true);
    }
}
