package com.cashtozcash.terminal.cash;

import com.cashtozcash.terminal.cash.cim.CimCashAcceptor;
import com.cashtozcash.terminal.cash.mock.MockCashAcceptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Выбор купюроприёмника: {@code terminal.cash.mode = mock | cim} (cim — C++ сервис по XFS4IoT). */
@Configuration
public class CashConfig {

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(name = "terminal.cash.mode", havingValue = "cim")
    CimCashAcceptor cimCashAcceptor(@Value("${terminal.cash.cim-url}") String url,
            @Value("${terminal.cash.command-timeout:15s}") Duration timeout, ObjectMapper mapper) {
        return new CimCashAcceptor(URI.create(url), mapper, timeout);
    }

    @Bean
    @ConditionalOnProperty(name = "terminal.cash.mode", havingValue = "mock", matchIfMissing = true)
    MockCashAcceptor mockCashAcceptor() {
        return new MockCashAcceptor();
    }
}
