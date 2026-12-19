package com.cashtozcash.terminal;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** Приложение поднимается, миграции Flyway применяются. */
@SpringBootTest
@ActiveProfiles("test")
class TerminalApplicationTests {

    @Test
    void contextLoads() {
    }
}
