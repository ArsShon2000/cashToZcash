package com.cashtozcash.terminal.rate;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code terminal.rate.*}: курс (тенге за 1 ZEC) и лимит одной операции. Пока фиксированный, из конфига. */
@ConfigurationProperties("terminal.rate")
public record RateProperties(BigDecimal kztPerZec, int maxAmountKzt) {
}
