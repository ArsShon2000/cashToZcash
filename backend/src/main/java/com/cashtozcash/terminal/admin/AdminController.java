package com.cashtozcash.terminal.admin;

import com.cashtozcash.terminal.transaction.domain.TxState;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * API админки (только чтение).
 * <ul>
 *   <li>{@code GET /api/admin/summary} — баланс кошелька, кассета, счётчики операций, проблемные</li>
 *   <li>{@code GET /api/admin/tx?state=COMPLETED&state=FAILED&limit=50} — последние операции</li>
 *   <li>{@code GET /api/admin/problems} — неудачные операции: наличные в кассете, ZEC не ушли</li>
 *   <li>{@code GET /api/admin/wallet} — только баланс кошелька</li>
 *   <li>{@code GET /api/admin/cassette} — только кассета</li>
 * </ul>
 * Пока без входа: адреса доступны только с этого компьютера (бэкенд слушает 127.0.0.1).
 */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final AdminService admin;

    public AdminController(AdminService admin) {
        this.admin = admin;
    }

    @GetMapping("/summary")
    public AdminService.Summary summary() {
        return admin.summary();
    }

    @GetMapping("/tx")
    public List<AdminService.Row> operations(@RequestParam(name = "state", required = false) List<TxState> states,
            @RequestParam(defaultValue = "50") int limit) {
        return admin.operations(states, limit);
    }

    @GetMapping("/problems")
    public List<AdminService.Row> problems(@RequestParam(defaultValue = "100") int limit) {
        return admin.operations(List.of(TxState.FAILED), limit);
    }

    @GetMapping("/wallet")
    public AdminService.WalletInfo wallet() {
        return admin.walletInfo();
    }

    @GetMapping("/cassette")
    public AdminService.Cassette cassette() {
        return admin.cassette();
    }
}
