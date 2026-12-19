package com.cashtozcash.terminal.rate;

import java.math.BigDecimal;

/**
 * Расчёт выдачи: из amountKzt удерживается комиссия feeKzt, остаток netKzt переводится в zatoshi по курсу.
 * Комиссию сети Zcash платит кошелёк терминала сверху — клиента она не касается.
 */
public record Quote(int amountKzt, BigDecimal feePercent, int feeKzt, int netKzt, Rate rate, long amountZatoshi) {

    public String amountZec() {
        return RateService.zec(amountZatoshi);
    }
}
