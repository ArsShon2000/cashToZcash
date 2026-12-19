package com.cashtozcash.terminal.wallet;

import com.cashtozcash.terminal.wallet.mock.MockZcashWallet;
import com.cashtozcash.terminal.wallet.rpc.RpcZcashWallet;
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
    ZcashWallet rpcZcashWallet(WalletProperties props, ObjectMapper mapper) {
        if (props.accountUuid() == null || props.accountUuid().isBlank()) {
            throw new IllegalStateException("terminal.wallet.account-uuid (ZALLET_ACCOUNT_UUID) is required in rpc mode");
        }
        var client = new ZalletRpcClient(props.rpcUrl(), props.rpcUser(), props.rpcPassword(), props.sendTimeout(), mapper);
        return new RpcZcashWallet(client, props.accountUuid(), props.fundSource());
    }

    @Bean
    @ConditionalOnProperty(name = "terminal.wallet.mode", havingValue = "mock", matchIfMissing = true)
    ZcashWallet mockZcashWallet() {
        return new MockZcashWallet();
    }
}
