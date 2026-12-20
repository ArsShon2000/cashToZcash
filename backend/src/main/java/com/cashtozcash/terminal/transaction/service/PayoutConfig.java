package com.cashtozcash.terminal.transaction.service;

import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Выдача ZEC в одном отдельном потоке: ответ «подтверждено» приходит сразу, выплаты идут строго по очереди.
 * terminal.payout.async=false — синхронно (тесты).
 */
@Configuration
@EnableConfigurationProperties(IdleProperties.class)
public class PayoutConfig {

    @Bean(name = "payoutExecutor", destroyMethod = "")
    Executor payoutExecutor(@Value("${terminal.payout.async:true}") boolean async) {
        if (!async) {
            return Runnable::run;
        }
        return Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "payout");
            t.setDaemon(true);
            return t;
        });
    }
}
