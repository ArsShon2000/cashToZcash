package com.cashtozcash.terminal.transaction.service;

import com.cashtozcash.terminal.transaction.domain.TxState;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Событие операции для киоска (SSE). Типы: CREATED, CASH_IN_STARTED, NOTE_ACCEPTED, NOTE_REJECTED,
 * LIMIT_EXCEEDED, DEVICE_ERROR, CASH_COMMITTED, SENDING, DONE, ERROR, ROLLED_BACK.
 */
public record TxEvent(UUID txId, String type, TxState state, Map<String, Object> payload, Instant at) {

    public boolean isFinal() {
        return state == TxState.COMPLETED || state == TxState.FAILED || state == TxState.ROLLED_BACK;
    }
}
