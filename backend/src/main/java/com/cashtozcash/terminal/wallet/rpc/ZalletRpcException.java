package com.cashtozcash.terminal.wallet.rpc;

/** Ошибка, которую вернул zallet ({@code error.code}, {@code error.message}), или сбой связи (code 0). */
public class ZalletRpcException extends RuntimeException {

    private final int code;

    public ZalletRpcException(int code, String message) {
        super(message);
        this.code = code;
    }

    public ZalletRpcException(String message, Throwable cause) {
        super(message, cause);
        this.code = 0;
    }

    public int code() {
        return code;
    }
}
