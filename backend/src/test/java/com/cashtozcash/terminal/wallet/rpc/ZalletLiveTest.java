package com.cashtozcash.terminal.wallet.rpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assumptions.assumeThat;

import com.cashtozcash.terminal.wallet.WalletNotReadyException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Проверки против настоящего zallet на этом компьютере. Ничего не отправляют.
 *
 * <p>Настройки берутся из переменных окружения, а если их нет — из {@code infra/zallet/rpc.env}
 * (файл в .gitignore). Ни того, ни другого нет или zallet не запущен — тесты пропускаются.
 */
class ZalletLiveTest {


    static final String TERMINAL_UA = RpcZcashWalletTest.UA;
    static final String FAUCET_UA = "utest1pmslle44wr0egglc2ec6dxglu6k3qmca2xkrmpcfr8hl5kqpkt9mwxy5lu00qut7xke3sudxtckm5l0x7f2yk3403peep4hppykhh5jn";

    ZalletRpcClient rpc;
    RpcZcashWallet wallet;

    @BeforeEach
    void connect() {
        Map<String, String> cfg = config();
        String password = cfg.get("ZALLET_RPC_PASSWORD");
        Assumptions.assumeTrue(password != null && !password.isBlank(),
                "no ZALLET_RPC_PASSWORD and no infra/zallet/rpc.env — live tests skipped");
        rpc = new ZalletRpcClient(
                cfg.getOrDefault("ZALLET_RPC_URL", "http://127.0.0.1:28232"),
                cfg.getOrDefault("ZALLET_RPC_USER", "terminal"),
                password, Duration.ofSeconds(30), new ObjectMapper());
        wallet = new RpcZcashWallet(rpc, cfg.get("ZALLET_ACCOUNT_UUID"), "terminal", "orchard");
        try {
            rpc.call("getwalletstatus");
        } catch (ZalletRpcException e) {
            Assumptions.assumeTrue(false, "zallet is not reachable — live tests skipped: " + e.getMessage());
        }
    }

    /** rpc.env (если найден), поверх — переменные окружения. */
    static Map<String, String> config() {
        Map<String, String> cfg = new HashMap<>();
        for (Path p : new Path[] {Path.of("../infra/zallet/rpc.env"), Path.of("infra/zallet/rpc.env")}) {
            if (Files.isRegularFile(p)) {
                try {
                    for (String line : Files.readAllLines(p)) {
                        int eq = line.indexOf('=');
                        if (eq > 0 && !line.startsWith("#")) {
                            cfg.put(line.substring(0, eq).trim(), line.substring(eq + 1).trim());
                        }
                    }
                } catch (IOException e) {
                    throw new IllegalStateException("cannot read " + p, e);
                }
                break;
            }
        }
        for (String k : new String[] {"ZALLET_RPC_URL", "ZALLET_RPC_USER", "ZALLET_RPC_PASSWORD", "ZALLET_ACCOUNT_UUID"}) {
            String v = System.getenv(k);
            if (v != null && !v.isBlank()) {
                cfg.put(k, v);
            }
        }
        return cfg;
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
