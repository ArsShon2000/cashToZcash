package com.cashtozcash.terminal.wallet.mock;

import com.cashtozcash.terminal.wallet.ZcashWallet;
import java.util.HexFormat;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

/** Заглушка: 10 ZEC на балансе, отправка мгновенная, txid случайный. В сеть ничего не уходит. */
public class MockZcashWallet implements ZcashWallet {

    private final AtomicLong balance = new AtomicLong(10_0000_0000L);

    @Override
    public boolean isValidAddress(String address) {
        if (address == null) {
            return false;
        }
        String a = address.trim();
        return (a.startsWith("utest1") && a.length() > 100) || (a.startsWith("tm") && a.length() == 35);
    }

    @Override
    public long spendableBalanceZatoshi() {
        return balance.get();
    }

    @Override
    public String send(String toAddress, long amountZatoshi, String memo) {
        if (balance.addAndGet(-amountZatoshi) < 0) {
            balance.addAndGet(amountZatoshi);
            throw new IllegalStateException("mock wallet: insufficient funds");
        }
        byte[] txid = new byte[32];
        ThreadLocalRandom.current().nextBytes(txid);
        return HexFormat.of().formatHex(txid);
    }
}
