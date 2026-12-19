package com.cashtozcash.terminal.wallet;

/** Кошелёк терминала. Суммы в zatoshi (1 ZEC = 100 000 000 zatoshi). */
public interface ZcashWallet {

    /**
     * Адрес корректен и из сети кошелька. Принимаются unified-адреса с Orchard или Sapling
     * (testnet: {@code utest1…}) и прозрачные ({@code tm…}).
     */
    boolean isValidAddress(String address);

    /** Доступный для отправки баланс аккаунта терминала (не меньше 1 подтверждения). */
    long spendableBalanceZatoshi();

    /**
     * Отправить ZEC и дождаться, пока транзакция будет подписана и отправлена в сеть.
     *
     * @param memo текст для получателя или {@code null}; на прозрачные адреса не отправляется
     * @return txid
     * @throws WalletNotReadyException кошелёк ещё синхронизируется
     */
    String send(String toAddress, long amountZatoshi, String memo);
}
