package com.cashtozcash.terminal.rate;

import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code terminal.rate.*}.
 *
 * @param source       live — рыночный курс из интернета; fixed — только kztPerZec из конфига
 * @param kztPerZec    фиксированный курс; в режиме live — запасной, если интернета нет
 * @param feePercent   комиссия терминала, % от внесённой суммы
 * @param maxAmountKzt лимит одной операции
 * @param refresh      как часто обновлять рыночный курс
 * @param maxAge       сколько можно пользоваться последним рыночным курсом, если источники недоступны
 */
@ConfigurationProperties("terminal.rate")
public record RateProperties(
        @DefaultValue("live") String source,
        BigDecimal kztPerZec,
        @DefaultValue("3") BigDecimal feePercent,
        @DefaultValue("100000") int maxAmountKzt,
        @DefaultValue("60s") Duration refresh,
        @DefaultValue("30m") Duration maxAge) {
}
