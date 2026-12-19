package com.cashtozcash.terminal.wallet;

import com.cashtozcash.terminal.wallet.mock.MockZcashWallet;
import com.cashtozcash.terminal.wallet.rpc.RpcZcashWallet;
import com.cashtozcash.terminal.wallet.rpc.ZalletHealthIndicator;
import com.cashtozcash.terminal.wallet.rpc.ZalletRpcClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Выбор реализации кошелька: {@code terminal.wallet.mode = mock | rpc}. */
@Configuration
@EnableConfigurationProperties(WalletProperties.class)
public class WalletConfig {

    @Bean
    @ConditionalOnProperty(name = "terminal.wallet.mode", havingValue = "rpc")
    ZalletRpcClient zalletRpcClient(WalletProperties props, ObjectMapper mapper) {
        if (props.rpcPassword() == null || props.rpcPassword().isBlank()) {
            throw new IllegalStateException("terminal.wallet.rpc-password is empty: set ZALLET_RPC_PASSWORD "
                    + "or run from backend/ with profile zallet (reads ../infra/zallet/rpc.env)");
        }
        return new ZalletRpcClient(props.rpcUrl(), props.rpcUser(), props.rpcPassword(), props.sendTimeout(), mapper);
    }

    @Bean
    @ConditionalOnProperty(name = "terminal.wallet.mode", havingValue = "rpc")
    ZcashWallet rpcZcashWallet(WalletProperties props, ZalletRpcClient client) {
        if (props.accountUuid() == null || props.accountUuid().isBlank()) {
            throw new IllegalStateException("terminal.wallet.account-uuid (ZALLET_ACCOUNT_UUID) is required in rpc mode");
        }
        return new RpcZcashWallet(client, props.accountUuid(), props.fundSource());
    }

    @Bean(name = "zallet")
    @ConditionalOnProperty(name = "terminal.wallet.mode", havingValue = "rpc")
    ZalletHealthIndicator zalletHealthIndicator(ZalletRpcClient client) {
        return new ZalletHealthIndicator(client);
    }

    @Bean
    @ConditionalOnProperty(name = "terminal.wallet.mode", havingValue = "mock", matchIfMissing = true)
    ZcashWallet mockZcashWallet() {
        return new MockZcashWallet();
    }
}
