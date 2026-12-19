package com.cashtozcash.terminal.rate;

import java.math.BigDecimal;
import java.time.Instant;

/** Курс: сколько тенге стоит 1 ZEC, откуда он и когда получен. fallback — это фиксированный курс из конфига. */
public record Rate(BigDecimal kztPerZec, String source, Instant updatedAt, boolean fallback) {
}
