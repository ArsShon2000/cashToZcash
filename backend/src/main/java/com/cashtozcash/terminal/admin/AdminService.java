package com.cashtozcash.terminal.admin;

import static com.cashtozcash.terminal.transaction.domain.TxState.ACCEPTING;
import static com.cashtozcash.terminal.transaction.domain.TxState.CASH_COMMITTED;
import static com.cashtozcash.terminal.transaction.domain.TxState.COMPLETED;
import static com.cashtozcash.terminal.transaction.domain.TxState.CREATED;
import static com.cashtozcash.terminal.transaction.domain.TxState.FAILED;
import static com.cashtozcash.terminal.transaction.domain.TxState.ROLLED_BACK;
import static com.cashtozcash.terminal.transaction.domain.TxState.SENDING;

import com.cashtozcash.terminal.rate.RateService;
import com.cashtozcash.terminal.transaction.domain.TxState;
import com.cashtozcash.terminal.transaction.persistence.TransactionEntity;
import com.cashtozcash.terminal.transaction.persistence.TransactionNoteRepository;
import com.cashtozcash.terminal.transaction.persistence.TransactionRepository;
import com.cashtozcash.terminal.wallet.ZcashWallet;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

/** Данные для админки. Только чтение: управляет операциями киоск, а купюроприёмником — сам CIM. */
@Service
public class AdminService {

    /** После CashInEnd купюры лежат в кассете, что бы ни случилось с выдачей ZEC. */
    static final List<TxState> CASH_IN_CASSETTE = List.of(CASH_COMMITTED, SENDING, COMPLETED, FAILED);

    private final TransactionRepository txs;
    private final TransactionNoteRepository notes;
    private final ZcashWallet wallet;

    public AdminService(TransactionRepository txs, TransactionNoteRepository notes, ZcashWallet wallet) {
        this.txs = txs;
        this.notes = notes;
        this.wallet = wallet;
    }

    // ------------------------------------------------------------------ ответы

    public record Summary(WalletInfo wallet, Cassette cassette, Operations operations, Problems problems, Instant at) {}

    /** @param ready кошелёк отвечает; иначе {@code error} — почему (не запущен, синхронизируется…) */
    public record WalletInfo(boolean ready, Long spendableZatoshi, String spendableZec, String error) {}

    /** Сколько денег в кассете: купюры всех операций после CashInEnd. */
    public record Cassette(long totalKzt, long notesCount, List<NoteCount> notes) {}

    public record NoteCount(int denominationKzt, long count, long sumKzt) {}

    /**
     * @param cashInKzt   внесено наличными за всё время (только зачисленные в кассету)
     * @param feeKzt      заработано комиссией (по завершённым)
     * @param sentZec     отправлено клиентам (по завершённым)
     */
    public record Operations(long total, long completed, long failed, long cancelled, long open, long inProgress,
            long cashInKzt, long feeKzt, String sentZec) {}

    /** Неудачные операции: наличные в кассете, ZEC клиенту не ушли — разбирает оператор. */
    public record Problems(long count, long cashKeptKzt) {}

    public record Row(UUID id, TxState state, Instant createdAt, Instant updatedAt, String address, int amountKzt,
            Integer feeKzt, String amountZec, String rateSource, String txid, String explorerUrl, String error,
            Integer minedHeight, Instant minedAt) {

        static Row of(TransactionEntity t) {
            return new Row(t.getId(), t.getState(), t.getCreatedAt(), t.getUpdatedAt(), t.getToAddress(),
                    t.getAmountKzt(), t.getFeeKzt(),
                    t.getAmountZatoshi() == null ? null : RateService.zec(t.getAmountZatoshi()), t.getRateSource(),
                    t.getTxid(),
                    t.getTxid() == null ? null : "https://testnet.zcashexplorer.app/transactions/" + t.getTxid(),
                    t.getError(), t.getMinedHeight(), t.getMinedAt());
        }
    }

    // ------------------------------------------------------------------ запросы

    public Summary summary() {
        Map<TxState, long[]> byState = new EnumMap<>(TxState.class);
        for (Object[] r : txs.statsByState()) {
            byState.put((TxState) r[0], new long[] {num(r[1]), num(r[2]), num(r[3]), num(r[4])});
        }
        long[] zero = new long[4];
        long total = byState.values().stream().mapToLong(v -> v[0]).sum();
        long cashIn = CASH_IN_CASSETTE.stream().mapToLong(s -> byState.getOrDefault(s, zero)[1]).sum();
        long[] completed = byState.getOrDefault(COMPLETED, zero);
        long[] failed = byState.getOrDefault(FAILED, zero);
        Operations ops = new Operations(total, completed[0], failed[0], byState.getOrDefault(ROLLED_BACK, zero)[0],
                count(byState, CREATED) + count(byState, ACCEPTING),
                count(byState, CASH_COMMITTED) + count(byState, SENDING),
                cashIn, completed[2], RateService.zec(completed[3]));
        return new Summary(walletInfo(), cassette(), ops, new Problems(failed[0], failed[1]), Instant.now());
    }

    public WalletInfo walletInfo() {
        try {
            long zat = wallet.spendableBalanceZatoshi();
            return new WalletInfo(true, zat, RateService.zec(zat), null);
        } catch (RuntimeException e) {
            return new WalletInfo(false, null, null, e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
    }

    public Cassette cassette() {
        List<NoteCount> list = new ArrayList<>();
        long totalKzt = 0;
        long count = 0;
        for (Object[] r : notes.acceptedByDenomination(CASH_IN_CASSETTE)) {
            int denomination = (int) num(r[0]);
            long n = num(r[1]);
            list.add(new NoteCount(denomination, n, denomination * n));
            totalKzt += denomination * n;
            count += n;
        }
        return new Cassette(totalKzt, count, list);
    }

    /** Последние операции; {@code states} пустой — все. */
    public List<Row> operations(List<TxState> states, int limit) {
        PageRequest page = PageRequest.of(0, Math.max(1, Math.min(limit, 500)));
        List<TransactionEntity> list = states == null || states.isEmpty()
                ? txs.findAllByOrderByCreatedAtDesc(page)
                : txs.findByStateInOrderByCreatedAtDesc(states, page);
        return list.stream().map(Row::of).toList();
    }

    private static long count(Map<TxState, long[]> byState, TxState s) {
        long[] v = byState.get(s);
        return v == null ? 0 : v[0];
    }

    private static long num(Object o) {
        return o == null ? 0 : ((Number) o).longValue();
    }
}
