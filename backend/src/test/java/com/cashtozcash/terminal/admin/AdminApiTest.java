package com.cashtozcash.terminal.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.cashtozcash.terminal.cash.mock.MockCashAcceptor;
import com.cashtozcash.terminal.transaction.domain.TxState;
import com.cashtozcash.terminal.transaction.persistence.TransactionEntity;
import com.cashtozcash.terminal.transaction.persistence.TransactionRepository;
import com.cashtozcash.terminal.transaction.service.TransactionService;
import com.cashtozcash.terminal.wallet.WalletNotReadyException;
import com.cashtozcash.terminal.wallet.ZcashWallet;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

/** Админка видит, что сделал киоск. База общая с другими тестами, поэтому сравниваем «до» и «после». */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminApiTest {

    static final String T_ADDR = "tmBsTi2xWTjUdEXnuTceL7fecEQKeWaPDJd";

    @Autowired MockMvc mvc;
    @Autowired AdminService admin;
    @Autowired TransactionService service;
    @Autowired TransactionRepository txs;
    @Autowired MockCashAcceptor cash;
    @MockitoSpyBean ZcashWallet wallet;

    @AfterEach
    void cleanUp() {
        for (TransactionEntity t : txs.findAll()) {
            if (t.getState() == TxState.ACCEPTING || t.getState() == TxState.CREATED) {
                service.cancel(t.getId());
            }
        }
        reset(wallet);
    }

    @Test
    void summaryCountsCassetteOperationsAndProblems() throws Exception {
        AdminService.Summary before = admin.summary();

        UUID done = service.create(T_ADDR).getId();          // 6 000 ₸ → ZEC отправлены
        cash.insert(done, 5000);
        cash.insert(done, 1000);
        service.confirm(done);

        doThrow(new WalletNotReadyException("catching up")).when(wallet).send(anyString(), anyLong(), anyString());
        UUID failed = service.create(T_ADDR).getId();        // 2 000 ₸ в кассете, ZEC не ушли
        cash.insert(failed, 2000);
        service.confirm(failed);
        reset(wallet);

        UUID cancelled = service.create(T_ADDR).getId();     // 10 000 ₸ вернули клиенту — не в кассете
        cash.insert(cancelled, 10000);
        service.cancel(cancelled);

        AdminService.Summary after = admin.summary();

        assertThat(after.cassette().totalKzt() - before.cassette().totalKzt()).isEqualTo(8000);
        assertThat(after.cassette().notesCount() - before.cassette().notesCount()).isEqualTo(3);
        Map<Integer, Long> b = byDenomination(before.cassette());
        Map<Integer, Long> a = byDenomination(after.cassette());
        assertThat(a.getOrDefault(5000, 0L) - b.getOrDefault(5000, 0L)).isEqualTo(1);
        assertThat(a.getOrDefault(1000, 0L) - b.getOrDefault(1000, 0L)).isEqualTo(1);
        assertThat(a.getOrDefault(2000, 0L) - b.getOrDefault(2000, 0L)).isEqualTo(1);
        assertThat(a.getOrDefault(10000, 0L) - b.getOrDefault(10000, 0L)).isZero();

        assertThat(after.operations().total() - before.operations().total()).isEqualTo(3);
        assertThat(after.operations().completed() - before.operations().completed()).isEqualTo(1);
        assertThat(after.operations().failed() - before.operations().failed()).isEqualTo(1);
        assertThat(after.operations().cancelled() - before.operations().cancelled()).isEqualTo(1);
        assertThat(after.operations().cashInKzt() - before.operations().cashInKzt()).isEqualTo(8000);
        assertThat(after.operations().feeKzt() - before.operations().feeKzt()).isEqualTo(180);   // 3 % от 6 000
        assertThat(after.problems().count() - before.problems().count()).isEqualTo(1);
        assertThat(after.problems().cashKeptKzt() - before.problems().cashKeptKzt()).isEqualTo(2000);
        assertThat(after.wallet().ready()).isTrue();

        mvc.perform(get("/api/admin/problems"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(failed.toString()))
                .andExpect(jsonPath("$[0].state").value("FAILED"))
                .andExpect(jsonPath("$[0].amountKzt").value(2000))
                .andExpect(jsonPath("$[0].error").isString());
        mvc.perform(get("/api/admin/tx").param("state", "COMPLETED").param("limit", "1"))
                .andExpect(jsonPath("$[0].id").value(done.toString()))
                .andExpect(jsonPath("$[0].txid").isString())
                .andExpect(jsonPath("$[0].explorerUrl").isString());
        mvc.perform(get("/api/admin/tx").param("limit", "3"))
                .andExpect(jsonPath("$[0].id").value(cancelled.toString()));
        mvc.perform(get("/api/admin/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cassette.totalKzt").isNumber())
                .andExpect(jsonPath("$.wallet.spendableZec").isString());
    }

    @Test
    void walletDownIsReportedNotThrown() throws Exception {
        doThrow(new IllegalStateException("connection refused")).when(wallet).spendableBalanceZatoshi();
        mvc.perform(get("/api/admin/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.wallet.ready").value(false))
                .andExpect(jsonPath("$.wallet.error").value("connection refused"));
    }

    private static Map<Integer, Long> byDenomination(AdminService.Cassette c) {
        return c.notes().stream().collect(Collectors.toMap(AdminService.NoteCount::denominationKzt,
                AdminService.NoteCount::count, (x, y) -> x, java.util.HashMap::new));
    }
}
