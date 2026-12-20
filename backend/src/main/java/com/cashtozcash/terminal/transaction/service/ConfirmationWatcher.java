package com.cashtozcash.terminal.transaction.service;

import com.cashtozcash.terminal.chain.Chain;
import com.cashtozcash.terminal.transaction.domain.TxState;
import com.cashtozcash.terminal.transaction.persistence.TransactionEntity;
import com.cashtozcash.terminal.transaction.persistence.TransactionRepository;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Следит за отправленными транзакциями: как только нода видит транзакцию в блоке, операция получает
 * {@code mined_height} и событие MINED — киоск показывает «Подтверждено в блоке N».
 * Смотрит только операции за последние {@code terminal.chain.watch-for} (6 ч).
 */
@Component
public class ConfirmationWatcher {

    private static final Logger log = LoggerFactory.getLogger(ConfirmationWatcher.class);

    private final TransactionRepository txs;
    private final TransactionService service;
    private final Chain chain;
    private final Duration watchFor;

    public ConfirmationWatcher(TransactionRepository txs, TransactionService service, Chain chain,
            @Value("${terminal.chain.watch-for:6h}") Duration watchFor) {
        this.txs = txs;
        this.service = service;
        this.chain = chain;
        this.watchFor = watchFor;
    }

    @Scheduled(fixedDelayString = "${terminal.chain.check:5s}", initialDelayString = "${terminal.chain.check:5s}")
    public void check() {
        for (TransactionEntity tx : txs.findByStateAndMinedHeightIsNullAndTxidIsNotNullAndUpdatedAtAfter(
                TxState.COMPLETED, Instant.now().minus(watchFor))) {
            try {
                chain.mined(tx.getTxid()).ifPresent(m -> {
                    log.info("operation {}: txid {} in block {}", tx.getId(), tx.getTxid(), m.height());
                    service.markMined(tx.getId(), m.height(), m.blockTime());
                });
            } catch (RuntimeException e) {
                log.warn("cannot check txid {}: {}", tx.getTxid(), e.getMessage());
                return; // нода не отвечает — попробуем в следующий раз
            }
        }
    }
}
