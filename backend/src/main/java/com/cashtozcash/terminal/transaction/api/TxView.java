package com.cashtozcash.terminal.transaction.api;

import com.cashtozcash.terminal.rate.RateService;
import com.cashtozcash.terminal.transaction.domain.TxState;
import com.cashtozcash.terminal.transaction.persistence.TransactionEntity;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Операция глазами киоска. amountZec — к выдаче (после подтверждения) или предварительный расчёт (во время приёма). */
public record TxView(UUID id, TxState state, String address, int amountKzt, String amountZec, boolean amountZecFinal,
        BigDecimal kztPerZec, String txid, String explorerUrl, String error, Instant createdAt) {

    static TxView of(TransactionEntity t, RateService rates) {
        boolean locked = t.getAmountZatoshi() != null;
        String zec = locked ? RateService.zec(t.getAmountZatoshi()) : RateService.zec(rates.toZatoshi(t.getAmountKzt()));
        return new TxView(t.getId(), t.getState(), t.getToAddress(), t.getAmountKzt(), zec, locked,
                locked ? t.getRateKztPerZec() : rates.kztPerZec(), t.getTxid(),
                t.getTxid() == null ? null : "https://testnet.zcashexplorer.app/transactions/" + t.getTxid(),
                t.getError(), t.getCreatedAt());
    }
}
