package com.cashtozcash.terminal.cash;

import java.util.UUID;

/** Купюроприёмник (XFS4IoT CIM): CashInStart → CashIn → CashInEnd / CashInRollback. */
public interface CashAcceptor {

    /** Открыть приём купюр для транзакции. События приходят в listener. */
    void startCashIn(UUID txId, CashEventListener listener);

    /** Зафиксировать купюры в кассете (CashInEnd). После этого можно отправлять ZEC. */
    void endCashIn(UUID txId);

    /** Вернуть купюры клиенту (CashInRollback). */
    void rollback(UUID txId);
}
