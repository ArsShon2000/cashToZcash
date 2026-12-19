package com.cashtozcash.terminal.wallet;

/** Кошелёк ещё догоняет сеть: баланс и отправка недоступны (zallet RPC error -10). */
public class WalletNotReadyException extends RuntimeException {
    public WalletNotReadyException(String message) {
        super(message);
    }
}
