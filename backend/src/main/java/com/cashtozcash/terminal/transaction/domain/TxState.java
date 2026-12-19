package com.cashtozcash.terminal.transaction.domain;

/** Состояния транзакции. ZEC отправляются только из CASH_COMMITTED. */
public enum TxState {
    CREATED,
    ACCEPTING,
    CASH_COMMITTED,
    SENDING,
    COMPLETED,
    ROLLED_BACK,
    FAILED
}
