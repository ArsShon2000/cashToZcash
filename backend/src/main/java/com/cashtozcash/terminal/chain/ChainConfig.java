package com.cashtozcash.terminal.chain;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Нода выбирается вместе с кошельком: {@code terminal.wallet.mode = rpc} — Zebra, иначе заглушка. */
@Configuration
public class ChainConfig {

    @Bean
    @ConditionalOnProperty(name = "terminal.wallet.mode", havingValue = "rpc")
    Chain zebraChain(@Value("${terminal.chain.rpc-url:http://127.0.0.1:18232}") String url, ObjectMapper mapper) {
        return new ZebraChain(url, mapper);
    }

    @Bean
    @ConditionalOnProperty(name = "terminal.wallet.mode", havingValue = "mock", matchIfMissing = true)
    Chain mockChain(@Value("${terminal.chain.mock-delay:20s}") Duration delay) {
        return new MockChain(delay);
    }
}
