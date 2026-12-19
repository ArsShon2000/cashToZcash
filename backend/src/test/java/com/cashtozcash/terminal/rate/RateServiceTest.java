package com.cashtozcash.terminal.rate;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class RateServiceTest {

    final RateService rates = new RateService(new RateProperties(new BigDecimal("150000"), 50000));

    @Test
    void convertsKztToZatoshiRoundingDown() {
        assertThat(rates.toZatoshi(150_000)).isEqualTo(100_000_000L);   // ровно 1 ZEC
        assertThat(rates.toZatoshi(7_000)).isEqualTo(4_666_666L);       // 0.04666666…6 → вниз
        assertThat(rates.toZatoshi(0)).isZero();
        assertThat(RateService.zec(4_666_666L)).isEqualTo("0.04666666");
    }
}
