package com.cashtozcash.terminal.wallet.rpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assumptions.assumeThat;

import com.cashtozcash.terminal.wallet.WalletNotReadyException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * Проверки против настоящего zallet на этом компьютере. Запускаются, только если заданы
 * ZALLET_RPC_PASSWORD и ZALLET_ACCOUNT_UUID (см. infra/zallet/rpc.env). Ничего не отправляют.
 */
@EnabledIfEnvironmentVariable(named = "ZALLET_RPC_PASSWORD", matches = ".+")
@EnabledIfEnvironmentVariable(named = "ZALLET_ACCOUNT_UUID", matches = ".+")
class ZalletLiveTest {

    static final String TERMINAL_UA = RpcZcashWalletTest.UA;
    static final String FAUCET_UA = "utest1pmslle44wr0egglc2ec6dxglu6k3qmca2xkrmpcfr8hl5kqpkt9mwxy5lu00qut7xke3sudxtckm5l0x7f2yk3403peep4hppykhh5jn";

    ZalletRpcClient rpc;
    RpcZcashWallet wallet;

    @BeforeEach
    void connect() {
        rpc = new ZalletRpcClient(
                System.getenv().getOrDefault("ZALLET_RPC_URL", "http://127.0.0.1:28232"),
                System.getenv().getOrDefault("ZALLET_RPC_USER", "terminal"),
                System.getenv("ZALLET_RPC_PASSWORD"),
                Duration.ofSeconds(30), new ObjectMapper());
        wallet = new RpcZcashWallet(rpc, System.getenv("ZALLET_ACCOUNT_UUID"), "orchard");
    }

    @Test
    void walletAnswers() {
        JsonNode status = rpc.call("getwalletstatus");
        assertThat(status.path("node_tip").path("height").asLong()).isPositive();
        System.out.printf("zallet: node %d, wallet %d%n",
                status.path("node_tip").path("height").asLong(), status.path("wallet_tip").path("height").asLong());
    }

    @Test
    void testnetAddressesAreValid() {
        assertThat(wallet.isValidAddress(TERMINAL_UA)).isTrue();
        assertThat(wallet.isValidAddress(FAUCET_UA)).isTrue();
        assertThat(wallet.isValidAddress("tmBsTi2xWTjUdEXnuTceL7fecEQKeWaPDJd")).isTrue();
    }

    @Test
    void mainnetAndBrokenAddressesAreRejected() {
        assertThat(wallet.isValidAddress("t1Hsc1LR8yKnbbe3twRp88p6vFfC5t7DLbs")).isFalse();
        assertThat(wallet.isValidAddress("utest1broken")).isFalse();
        assertThat(wallet.isValidAddress("hello")).isFalse();
    }

    @Test
    void balanceIsReadableOnceSynced() {
        try {
            long zat = wallet.spendableBalanceZatoshi();
            System.out.println("balance: " + RpcZcashWallet.zatoshiToZec(zat) + " TAZ");
            assertThat(zat).isNotNegative();
        } catch (WalletNotReadyException e) {
            assumeThat(false).as("wallet still syncing: " + e.getMessage()).isTrue();
        }
    }
}
