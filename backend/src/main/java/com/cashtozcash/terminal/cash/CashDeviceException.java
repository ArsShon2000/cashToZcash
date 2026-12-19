package com.cashtozcash.terminal.cash;

/** Купюроприёмник недоступен или отказал выполнить команду. */
public class CashDeviceException extends RuntimeException {

    public CashDeviceException(String message) {
        super(message);
    }

    public CashDeviceException(String message, Throwable cause) {
        super(message, cause);
    }
}
