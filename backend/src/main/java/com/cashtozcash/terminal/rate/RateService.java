package com.cashtozcash.terminal.rate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Перевод тенге в zatoshi по фиксированному курсу из конфига. Комиссии пока нет.
 * zatoshi = ⌊ KZT × 10⁸ / курс ⌋ — округляем вниз, чтобы не выдать больше, чем принято.
 */
@Configuration
@EnableConfigurationProperties(RateProperties.class)
public class RateService {

    private static final BigDecimal ZATOSHI_PER_ZEC = BigDecimal.valueOf(100_000_000L);

    private final RateProperties props;

    public RateService(RateProperties props) {
        if (props.kztPerZec() == null || props.kztPerZec().signum() <= 0) {
            throw new IllegalStateException("terminal.rate.kzt-per-zec must be positive");
        }
        this.props = props;
    }

    public long toZatoshi(int amountKzt) {
        if (amountKzt < 0) {
            throw new IllegalArgumentException("amount must not be negative: " + amountKzt);
        }
        return BigDecimal.valueOf(amountKzt).multiply(ZATOSHI_PER_ZEC)
                .divide(props.kztPerZec(), 0, RoundingMode.DOWN).longValueExact();
    }

    public static String zec(long zatoshi) {
        return BigDecimal.valueOf(zatoshi).movePointLeft(8).toPlainString();
    }

    public BigDecimal kztPerZec() {
        return props.kztPerZec();
    }

    public int maxAmountKzt() {
        return props.maxAmountKzt();
    }
}
