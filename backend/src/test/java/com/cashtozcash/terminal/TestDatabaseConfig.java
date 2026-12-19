package com.cashtozcash.terminal;

import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** В тестах схема "test" каждый раз пересоздаётся: clean + migrate. Данные приложения (схема public) не трогаются. */
@Configuration
@Profile("test")
class TestDatabaseConfig {

    @Bean
    FlywayMigrationStrategy cleanThenMigrate() {
        return flyway -> {
            flyway.clean();
            flyway.migrate();
        };
    }
}
