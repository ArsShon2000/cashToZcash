package com.cashtozcash.terminal.cash;

import java.util.UUID;

/** События купюроприёмника для одной транзакции. Номинал в тенге. */
public interface CashEventListener {

    void noteAccepted(UUID txId, int denominationKzt);

    void noteRejected(UUID txId, String reason);

    void deviceError(UUID txId, String message);
}
