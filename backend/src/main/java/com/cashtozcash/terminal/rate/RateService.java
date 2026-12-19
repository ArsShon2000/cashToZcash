package com.cashtozcash.terminal.rate;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Курс и комиссия.
 * <ul>
 *   <li>Курс: в режиме live — рыночный, обновляется в фоне раз в {@code refresh}; если источники недоступны,
 *       используется последний полученный (не старше {@code maxAge}), а потом фиксированный из конфига.</li>
 *   <li>Комиссия: {@code feeKzt = round(KZT × fee%)}, к выдаче {@code zatoshi = ⌊(KZT − feeKzt) × 10⁸ / курс⌋}
 *       — округляем вниз, чтобы не выдать больше, чем положено.</li>
 * </ul>
 */
@Configuration
@EnableScheduling
@EnableConfigurationProperties(RateProperties.class)
public class RateService {

    private static final Logger log = LoggerFactory.getLogger(RateService.class);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal ZATOSHI_PER_ZEC = BigDecimal.valueOf(100_000_000L);

    private final RateProperties props;
    private final MarketRateFetcher market;
    private final AtomicReference<Rate> lastMarket = new AtomicReference<>();

    @Autowired
    public RateService(RateProperties props, ObjectMapper mapper) {
        this(props, "live".equalsIgnoreCase(props.source()) ? new MarketRateFetcher(mapper) : null);
    }

    RateService(RateProperties props, MarketRateFetcher market) {
        if (props.kztPerZec() == null || props.kztPerZec().signum() <= 0) {
            throw new IllegalStateException("terminal.rate.kzt-per-zec must be positive (fallback rate)");
        }
        if (props.feePercent().signum() < 0 || props.feePercent().compareTo(HUNDRED) >= 0) {
            throw new IllegalStateException("terminal.rate.fee-percent must be in [0, 100)");
        }
        this.props = props;
        this.market = market;
    }

    /** Фоновое обновление рыночного курса. Первый раз — сразу после старта. */
    @Scheduled(initialDelay = 0, fixedDelayString = "${terminal.rate.refresh:60s}")
    public void refresh() {
        if (market == null) {
            return;
        }
        market.fetch().ifPresent(r -> {
            Rate prev = lastMarket.getAndSet(r);
            if (prev == null || prev.kztPerZec().compareTo(r.kztPerZec()) != 0) {
                log.info("ZEC rate {} KZT ({})", r.kztPerZec(), r.source());
            }
        });
    }

    /** Текущий курс: свежий рыночный, иначе фиксированный из конфига. */
    public Rate current() {
        Rate m = lastMarket.get();
        if (m != null && Duration.between(m.updatedAt(), Instant.now()).compareTo(props.maxAge()) <= 0) {
            return m;
        }
        return new Rate(props.kztPerZec(), "fixed", null, true);
    }

    public Quote quote(int amountKzt) {
        if (amountKzt < 0) {
            throw new IllegalArgumentException("amount must not be negative: " + amountKzt);
        }
        Rate rate = current();
        int fee = BigDecimal.valueOf(amountKzt).multiply(props.feePercent())
                .divide(HUNDRED, 0, RoundingMode.HALF_UP).intValueExact();
        int net = amountKzt - fee;
        long zatoshi = BigDecimal.valueOf(net).multiply(ZATOSHI_PER_ZEC)
                .divide(rate.kztPerZec(), 0, RoundingMode.DOWN).longValueExact();
        return new Quote(amountKzt, props.feePercent(), fee, net, rate, zatoshi);
    }

    public static String zec(long zatoshi) {
        return BigDecimal.valueOf(zatoshi).movePointLeft(8).toPlainString();
    }

    public BigDecimal feePercent() {
        return props.feePercent();
    }

    public int maxAmountKzt() {
        return props.maxAmountKzt();
    }
}
