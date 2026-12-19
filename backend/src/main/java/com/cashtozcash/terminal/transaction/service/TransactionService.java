package com.cashtozcash.terminal.transaction.service;

import static com.cashtozcash.terminal.transaction.domain.TxState.ACCEPTING;
import static com.cashtozcash.terminal.transaction.domain.TxState.CASH_COMMITTED;
import static com.cashtozcash.terminal.transaction.domain.TxState.CREATED;
import static com.cashtozcash.terminal.transaction.domain.TxState.ROLLED_BACK;
import static com.cashtozcash.terminal.transaction.domain.TxState.SENDING;

import com.cashtozcash.terminal.cash.CashAcceptor;
import com.cashtozcash.terminal.cash.CashDeviceException;
import com.cashtozcash.terminal.cash.CashEventListener;
import com.cashtozcash.terminal.common.ApiException;
import com.cashtozcash.terminal.rate.Quote;
import com.cashtozcash.terminal.rate.RateService;
import com.cashtozcash.terminal.transaction.domain.TxState;
import com.cashtozcash.terminal.transaction.persistence.TransactionEntity;
import com.cashtozcash.terminal.transaction.persistence.TransactionEventEntity;
import com.cashtozcash.terminal.transaction.persistence.TransactionEventRepository;
import com.cashtozcash.terminal.transaction.persistence.TransactionNoteEntity;
import com.cashtozcash.terminal.transaction.persistence.TransactionNoteRepository;
import com.cashtozcash.terminal.transaction.persistence.TransactionRepository;
import com.cashtozcash.terminal.wallet.WalletNotReadyException;
import com.cashtozcash.terminal.wallet.ZcashWallet;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

/**
 * Стейт-машина операции «наличные → ZEC».
 *
 * <pre>
 * CREATED → ACCEPTING → CASH_COMMITTED → SENDING → COMPLETED
 *              └→ ROLLED_BACK (отмена)        └→ FAILED (ошибка кошелька; наличные уже в кассете)
 * </pre>
 *
 * Правила: ZEC отправляются только после CashInEnd (CASH_COMMITTED) и ровно один раз — переход
 * CASH_COMMITTED → SENDING атомарный в БД. Одновременно открыта только одна операция: терминал один.
 */
@Service
public class TransactionService implements CashEventListener {

    private static final Logger log = LoggerFactory.getLogger(TransactionService.class);
    private static final List<TxState> ACTIVE = List.of(CREATED, ACCEPTING);

    private final TransactionRepository txs;
    private final TransactionNoteRepository notes;
    private final TransactionEventRepository events;
    private final CashAcceptor cash;
    private final ZcashWallet wallet;
    private final RateService rates;
    private final ApplicationEventPublisher publisher;
    private final Executor payoutExecutor;
    private final ObjectMapper mapper;

    public TransactionService(TransactionRepository txs, TransactionNoteRepository notes,
            TransactionEventRepository events, CashAcceptor cash, ZcashWallet wallet, RateService rates,
            ApplicationEventPublisher publisher, @Qualifier("payoutExecutor") Executor payoutExecutor,
            ObjectMapper mapper) {
        this.txs = txs;
        this.notes = notes;
        this.events = events;
        this.cash = cash;
        this.wallet = wallet;
        this.rates = rates;
        this.publisher = publisher;
        this.payoutExecutor = payoutExecutor;
        this.mapper = mapper;
    }

    // ------------------------------------------------------------------ API

    /** Клиент ввёл адрес: проверяем его и открываем приём купюр. */
    public synchronized TransactionEntity create(String address) {
        String a = address == null ? "" : address.trim();
        if (!wallet.isValidAddress(a)) {
            throw ApiException.badRequest("Неверный адрес. Нужен Zcash testnet-адрес utest1… или tm…");
        }
        if (txs.existsByStateIn(ACTIVE)) {
            throw ApiException.conflict("Терминал занят: предыдущая операция ещё не завершена");
        }
        TransactionEntity tx = txs.save(new TransactionEntity(UUID.randomUUID(), a));
        record(tx, null, "CREATED", Map.of("address", a));
        try {
            cash.startCashIn(tx.getId(), this);
        } catch (CashDeviceException e) {
            transition(tx, ROLLED_BACK, "DEVICE_ERROR", Map.of("message", e.getMessage()));
            throw e;
        }
        transition(tx, ACCEPTING, "CASH_IN_STARTED", Map.of("maxAmountKzt", rates.maxAmountKzt()));
        return tx;
    }

    /** Открытая операция (адрес введён, купюры ещё принимаются), если есть. Киоск восстанавливает её после перезагрузки. */
    public Optional<TransactionEntity> active() {
        return txs.findFirstByStateInOrderByCreatedAtDesc(ACTIVE);
    }

    public TransactionEntity get(UUID id) {
        return txs.findById(id).orElseThrow(() -> ApiException.notFound("Операция " + id + " не найдена"));
    }

    /** Клиент нажал «Подтвердить»: фиксируем купюры в кассете и запускаем выдачу ZEC. */
    public synchronized TransactionEntity confirm(UUID id) {
        TransactionEntity tx = get(id);
        if (tx.getState() != ACCEPTING) {
            throw ApiException.conflict("Подтвердить можно только во время приёма купюр (сейчас " + tx.getState() + ")");
        }
        if (tx.getAmountKzt() <= 0) {
            throw ApiException.conflict("Не внесено ни одной купюры");
        }
        if (tx.getAmountKzt() > rates.maxAmountKzt()) {
            throw ApiException.conflict("Превышен лимит " + rates.maxAmountKzt() + " ₸ — верните купюры");
        }
        int deposited;
        try {
            deposited = cash.endCashIn(id);
        } catch (CashDeviceException e) {
            // Купюры остались в накопителе: клиент может вернуть их кнопкой «Отмена».
            record(tx, ACCEPTING, "DEVICE_ERROR", Map.of("message", e.getMessage()));
            throw ApiException.conflict("Не удалось зачислить купюры: " + e.getMessage() + ". Нажмите «Вернуть купюры».");
        }
        if (deposited != tx.getAmountKzt()) {
            // Источник правды — устройство: в кассете лежит deposited.
            record(tx, ACCEPTING, "AMOUNT_MISMATCH", Map.of("countedKzt", tx.getAmountKzt(), "depositedKzt", deposited));
            tx.setAmountKzt(deposited);
        }
        Quote q = rates.quote(tx.getAmountKzt());
        tx.lockPayout(q);
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("amountKzt", q.amountKzt());
        p.put("feePercent", q.feePercent());
        p.put("feeKzt", q.feeKzt());
        p.put("netKzt", q.netKzt());
        p.put("kztPerZec", q.rate().kztPerZec());
        p.put("rateSource", q.rate().source());
        p.put("amountZec", q.amountZec());
        transition(tx, CASH_COMMITTED, "CASH_COMMITTED", p);
        payoutExecutor.execute(() -> payout(id));
        return get(id);
    }

    /** Отмена до подтверждения: купюры возвращаются клиенту. */
    public synchronized TransactionEntity cancel(UUID id) {
        TransactionEntity tx = get(id);
        if (tx.getState() != ACCEPTING && tx.getState() != CREATED) {
            throw ApiException.conflict("Отменить можно только до подтверждения (сейчас " + tx.getState() + ")");
        }
        if (tx.getState() == ACCEPTING) {
            cash.rollback(id);
        }
        transition(tx, ROLLED_BACK, "ROLLED_BACK", Map.of("returnedKzt", tx.getAmountKzt()));
        return tx;
    }

    public List<TransactionEventEntity> events(UUID id) {
        get(id);
        return events.findByTransactionIdOrderByIdAsc(id);
    }

    /** Сколько ZEC клиент получит за текущую сумму (за вычетом комиссии) — для экрана «Вставьте купюры». */
    public String quoteZec(int amountKzt) {
        return rates.quote(amountKzt).amountZec();
    }

    // ------------------------------------------------------------------ cash events (поток купюроприёмника)

    @Override
    public synchronized void noteAccepted(UUID txId, int denominationKzt) {
        TransactionEntity tx = get(txId);
        if (tx.getState() != ACCEPTING) {
            log.warn("note {} ₸ for {} in state {} ignored", denominationKzt, txId, tx.getState());
            return;
        }
        tx.addKzt(denominationKzt);
        txs.save(tx);
        notes.save(new TransactionNoteEntity(txId, denominationKzt, true, null));
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("denomination", denominationKzt);
        p.put("totalKzt", tx.getAmountKzt());
        Quote q = rates.quote(tx.getAmountKzt());
        p.put("quoteZec", q.amountZec());
        p.put("feeKzt", q.feeKzt());
        record(tx, ACCEPTING, "NOTE_ACCEPTED", p);
        if (tx.getAmountKzt() > rates.maxAmountKzt()) {
            record(tx, ACCEPTING, "LIMIT_EXCEEDED", Map.of("maxAmountKzt", rates.maxAmountKzt(), "totalKzt", tx.getAmountKzt()));
        }
    }

    @Override
    public synchronized void noteRejected(UUID txId, String reason) {
        TransactionEntity tx = get(txId);
        notes.save(new TransactionNoteEntity(txId, null, false, reason));
        record(tx, tx.getState(), "NOTE_REJECTED", Map.of("reason", reason, "totalKzt", tx.getAmountKzt()));
    }

    @Override
    public synchronized void deviceError(UUID txId, String message) {
        TransactionEntity tx = get(txId);
        record(tx, tx.getState(), "DEVICE_ERROR", Map.of("message", message));
    }

    // ------------------------------------------------------------------ payout

    /** Выдача ZEC. Идёт в payoutExecutor; повторный вызов для той же операции ничего не делает. */
    void payout(UUID id) {
        if (txs.transition(id, CASH_COMMITTED, SENDING, Instant.now()) != 1) {
            log.warn("payout {} skipped: not in CASH_COMMITTED", id);
            return;
        }
        TransactionEntity tx = get(id);
        record(tx, CASH_COMMITTED, "SENDING", Map.of("amountZec", RateService.zec(tx.getAmountZatoshi())));
        try {
            String txid = wallet.send(tx.getToAddress(), tx.getAmountZatoshi(), "Cash->ZEC " + id.toString().substring(0, 8));
            tx.complete(txid);
            txs.save(tx);
            record(tx, SENDING, "DONE", Map.of("txid", txid,
                    "explorerUrl", "https://testnet.zcashexplorer.app/transactions/" + txid));
        } catch (RuntimeException e) {
            String msg = e instanceof WalletNotReadyException
                    ? "Кошелёк терминала ещё синхронизируется"
                    : "Ошибка отправки: " + e.getMessage();
            log.error("payout {} failed", id, e);
            tx.fail(msg);
            txs.save(tx);
            // Наличные уже в кассете — такую операцию оператор разбирает вручную.
            record(tx, SENDING, "ERROR", Map.of("error", msg, "cashKeptKzt", tx.getAmountKzt()));
        }
    }

    // ------------------------------------------------------------------ helpers

    private void transition(TransactionEntity tx, TxState to, String type, Map<String, Object> payload) {
        TxState from = tx.getState();
        tx.setState(to);
        txs.save(tx);
        record(tx, from, type, payload);
    }

    private void record(TransactionEntity tx, TxState from, String type, Map<String, Object> payload) {
        Instant now = Instant.now();
        String json;
        try {
            json = mapper.writeValueAsString(payload);
        } catch (Exception e) {
            json = "{}";
        }
        events.save(new TransactionEventEntity(tx.getId(), from == null ? null : from.name(), tx.getState().name(), type, json, now));
        publisher.publishEvent(new TxEvent(tx.getId(), type, tx.getState(), payload, now));
    }
}
