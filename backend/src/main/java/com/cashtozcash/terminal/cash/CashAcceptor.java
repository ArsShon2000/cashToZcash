package com.cashtozcash.terminal.cash;

import java.util.UUID;

/**
 * Купюроприёмник (XFS4IoT CIM): CashInStart → CashIn… → CashInEnd / CashInRollback.
 * Купюры приходят в {@link CashEventListener} по одной. Методы блокируют до ответа устройства.
 */
public interface CashAcceptor {

    /** Открыть приём купюр для транзакции. */
    void startCashIn(UUID txId, CashEventListener listener);

    /**
     * Зафиксировать купюры в кассете (CashInEnd). После этого можно отправлять ZEC.
     *
     * @return сколько тенге устройство положило в кассету — сверить с суммой принятых купюр
     * @throws CashDeviceException устройство отказало (например, замятие): купюры остались в накопителе
     */
    int endCashIn(UUID txId);

    /** Вернуть купюры клиенту (CashInRollback). */
    void rollback(UUID txId);
}
