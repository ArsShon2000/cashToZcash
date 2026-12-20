package com.cashtozcash.terminal.transaction.api;

import com.cashtozcash.terminal.rate.Quote;
import com.cashtozcash.terminal.rate.RateService;
import com.cashtozcash.terminal.transaction.domain.TxState;
import com.cashtozcash.terminal.transaction.persistence.TransactionEntity;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Операция глазами киоска. До подтверждения курс и комиссия — предварительные (amountZecFinal=false),
 * после подтверждения — зафиксированные в операции.
 */
public record TxView(UUID id, TxState state, String address, int amountKzt,
        BigDecimal feePercent, int feeKzt, int netKzt, String amountZec, boolean amountZecFinal,
        BigDecimal kztPerZec, String rateSource, String txid, String explorerUrl, String error, Instant createdAt,
        Long idleSecondsLeft, long idleWarningSeconds, int maxAmountKzt, Integer minedHeight, Instant minedAt) {

    /**
     * @param idleSecondsLeft через сколько секунд бездействия операция закроется сама; null — уже не открыта
     * @param idleWarningSeconds за сколько секунд до этого киоск спрашивает «Вы ещё здесь?»
     * @param maxAmountKzt лимит этой операции (по балансу кошелька на момент начала)
     * @param minedHeight блок, в который вошла транзакция; null — ещё не вошла (или не отправлена)
     */
    static TxView of(TransactionEntity t, RateService rates, Long idleSecondsLeft, long idleWarningSeconds, int maxAmountKzt) {
        String explorer = t.getTxid() == null ? null : "https://testnet.zcashexplorer.app/transactions/" + t.getTxid();
        if (t.getAmountZatoshi() != null) {
            int fee = t.getFeeKzt() == null ? 0 : t.getFeeKzt();
            return new TxView(t.getId(), t.getState(), t.getToAddress(), t.getAmountKzt(),
                    t.getFeePercent(), fee, t.getAmountKzt() - fee, RateService.zec(t.getAmountZatoshi()), true,
                    t.getRateKztPerZec(), t.getRateSource(), t.getTxid(), explorer, t.getError(), t.getCreatedAt(),
                    idleSecondsLeft, idleWarningSeconds, maxAmountKzt, t.getMinedHeight(), t.getMinedAt());
        }
        Quote q = rates.quote(t.getAmountKzt());
        return new TxView(t.getId(), t.getState(), t.getToAddress(), t.getAmountKzt(),
                q.feePercent(), q.feeKzt(), q.netKzt(), q.amountZec(), false,
                q.rate().kztPerZec(), q.rate().source(), t.getTxid(), explorer, t.getError(), t.getCreatedAt(),
                    idleSecondsLeft, idleWarningSeconds, maxAmountKzt, t.getMinedHeight(), t.getMinedAt());
    }
}
