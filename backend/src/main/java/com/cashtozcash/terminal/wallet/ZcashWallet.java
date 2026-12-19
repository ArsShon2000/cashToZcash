package com.cashtozcash.terminal.wallet;

/** Кошелёк терминала. Суммы в zatoshi (1 ZEC = 100 000 000 zatoshi). */
public interface ZcashWallet {

    /** Адрес из той же сети (testnet: utest1…, tm…, ztestsapling1…) и корректный. */
    boolean isValidAddress(String address);

    /** Доступный баланс аккаунта терминала. */
    long spendableBalanceZatoshi();

    /** Отправить ZEC. Возвращает id операции zallet (opid-…). */
    String send(String toAddress, long amountZatoshi, String memo);

    /** Статус операции: txid, если отправлена; исключение, если упала. */
    SendStatus status(String operationId);

    record SendStatus(String state, String txid, String error) {}
}
