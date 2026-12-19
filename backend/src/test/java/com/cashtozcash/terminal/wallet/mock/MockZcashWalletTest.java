package com.cashtozcash.terminal.wallet.mock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Заглушка кошелька: перевод уменьшает баланс и возвращает txid; без денег — отказ. */
class MockZcashWalletTest {

    static final String UA = "utest1ggzm6y0ysftdgv2239d2x5l7s083exq2gjkkngqtufv38d52e6j0yu877l5z74ejd9nvx8qcy5ak2q83yrtc04chzxxr88285nhhssnlwmlfzpnv3hgcuqlyyf7wgtx5x4dteutsprsra6yqy09degm3quxrrpel4tct2lkh40kxdpx8kkn9yxh62967rp4n8mzlyj7g782xjy4tupv";

    final MockZcashWallet wallet = new MockZcashWallet();

    @Test
    void transferReducesBalanceAndReturnsTxid() {
        long before = wallet.spendableBalanceZatoshi();

        String txid = wallet.send(UA, 4_120_000L, "Cash->ZEC");   // 0.0412 ZEC

        assertThat(txid).matches("[0-9a-f]{64}");
        assertThat(wallet.spendableBalanceZatoshi()).isEqualTo(before - 4_120_000L);
        System.out.printf("mock: sent 0.0412 ZEC, txid %s, balance %d -> %d zat%n",
                txid, before, wallet.spendableBalanceZatoshi());
    }

    @Test
    void eachTransferGetsItsOwnTxid() {
        assertThat(wallet.send(UA, 1, null)).isNotEqualTo(wallet.send(UA, 1, null));
    }

    @Test
    void transferBeyondBalanceFailsAndKeepsBalance() {
        long before = wallet.spendableBalanceZatoshi();

        assertThatThrownBy(() -> wallet.send(UA, before + 1, null)).isInstanceOf(IllegalStateException.class);
        assertThat(wallet.spendableBalanceZatoshi()).isEqualTo(before);
    }

    @Test
    void validatesTestnetAddressesByShape() {
        assertThat(wallet.isValidAddress(UA)).isTrue();
        assertThat(wallet.isValidAddress("tmBsTi2xWTjUdEXnuTceL7fecEQKeWaPDJd")).isTrue();
        assertThat(wallet.isValidAddress("t1Hsc1LR8yKnbbe3twRp88p6vFfC5t7DLbs")).isFalse();
        assertThat(wallet.isValidAddress("u1abc")).isFalse();
        assertThat(wallet.isValidAddress(null)).isFalse();
    }
}
