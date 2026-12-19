package com.cashtozcash.terminal.rate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class RateServiceTest {

    static RateProperties props(String source, String fee) {
        return new RateProperties(source, new BigDecimal("150000"), new BigDecimal(fee), 50000,
                Duration.ofSeconds(60), Duration.ofMinutes(30));
    }

    static MarketRateFetcher returning(Optional<Rate> r) {
        return new MarketRateFetcher(null) {
            @Override
            public Optional<Rate> fetch() {
                return r;
            }
        };
    }

    @Test
    void feeIsTakenBeforeConvertingAndZecRoundsDown() {
        RateService rates = new RateService(props("fixed", "3"), (MarketRateFetcher) null);
        Quote q = rates.quote(7000);
        assertThat(q.feeKzt()).isEqualTo(210);                       // 3 % от 7 000
        assertThat(q.netKzt()).isEqualTo(6790);
        assertThat(q.amountZatoshi()).isEqualTo(4_526_666L);         // 6 790 / 150 000 = 0.045266666…
        assertThat(q.amountZec()).isEqualTo("0.04526666");
        assertThat(q.rate().source()).isEqualTo("fixed");
        assertThat(rates.quote(0).amountZatoshi()).isZero();
    }

    @Test
    void zeroFeeGivesFullAmount() {
        RateService rates = new RateService(props("fixed", "0"), (MarketRateFetcher) null);
        assertThat(rates.quote(150_000).amountZatoshi()).isEqualTo(100_000_000L);
    }

    @Test
    void liveRateIsUsedOnceFetched() {
        Rate market = new Rate(new BigDecimal("318287"), "coingecko", Instant.now(), false);
        RateService rates = new RateService(props("live", "3"), returning(Optional.of(market)));
        assertThat(rates.current().source()).isEqualTo("fixed");     // до первого обновления — запасной
        rates.refresh();
        assertThat(rates.current().kztPerZec()).isEqualByComparingTo("318287");
        assertThat(rates.quote(10_000).rate().source()).isEqualTo("coingecko");
    }

    @Test
    void staleMarketRateFallsBackToFixed() {
        Rate old = new Rate(new BigDecimal("318287"), "coingecko", Instant.now().minus(Duration.ofHours(1)), false);
        RateService rates = new RateService(props("live", "3"), returning(Optional.of(old)));
        rates.refresh();
        assertThat(rates.current().fallback()).isTrue();
        assertThat(rates.current().kztPerZec()).isEqualByComparingTo("150000");
    }

    @Test
    void failedFetchKeepsLastGoodRate() {
        RateService rates = new RateService(props("live", "3"), returning(Optional.empty()));
        rates.refresh();
        assertThat(rates.current().source()).isEqualTo("fixed");
    }

    @Test
    void badFeeIsRejectedAtStartup() {
        assertThatThrownBy(() -> new RateService(props("fixed", "100"), (MarketRateFetcher) null))
                .isInstanceOf(IllegalStateException.class);
    }
}
