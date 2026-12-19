package com.cashtozcash.terminal.wallet.dev;

import com.cashtozcash.terminal.wallet.ZcashWallet;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Тестовый перевод через mock-кошелёк: {@code GET /api/dev/wallet}, {@code POST /api/dev/wallet/send}. */
@RestController
@RequestMapping("/api/dev/wallet")
@ConditionalOnProperty(name = "terminal.wallet.mode", havingValue = "mock", matchIfMissing = true)
public class DevWalletController {

    private final ZcashWallet wallet;

    public DevWalletController(ZcashWallet wallet) {
        this.wallet = wallet;
    }

    public record SendRequest(String address, BigDecimal amountZec, String memo) {}

    @GetMapping
    public Map<String, Object> status() {
        long zat = wallet.spendableBalanceZatoshi();
        return Map.of("mode", "mock", "balanceZatoshi", zat, "balanceZec", toZec(zat));
    }

    @PostMapping("/send")
    public ResponseEntity<Map<String, Object>> send(@RequestBody SendRequest req) {
        if (req.address() == null || !wallet.isValidAddress(req.address())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Неверный адрес: нужен testnet utest1… или tm…"));
        }
        if (req.amountZec() == null || req.amountZec().signum() <= 0 || req.amountZec().scale() > 8) {
            return ResponseEntity.badRequest().body(Map.of("error", "Сумма должна быть больше 0, не больше 8 знаков после запятой"));
        }
        long amount = req.amountZec().movePointRight(8).longValueExact();
        long before = wallet.spendableBalanceZatoshi();
        try {
            String txid = wallet.send(req.address(), amount, req.memo());
            long after = wallet.spendableBalanceZatoshi();
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("txid", txid);
            body.put("amountZec", toZec(amount));
            body.put("balanceBeforeZec", toZec(before));
            body.put("balanceAfterZec", toZec(after));
            return ResponseEntity.ok(body);
        } catch (IllegalStateException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    private static String toZec(long zat) {
        return BigDecimal.valueOf(zat).movePointLeft(8).toPlainString();
    }
}
