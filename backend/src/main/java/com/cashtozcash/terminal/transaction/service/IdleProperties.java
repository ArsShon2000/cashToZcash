package com.cashtozcash.terminal.transaction.service;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Таймаут бездействия клиента ({@code terminal.idle.*}).
 *
 * @param timeout через сколько после последнего действия (ввод адреса, купюра, касание экрана) брошенная операция
 *                закрывается: без купюр — отменяется, с купюрами — подтверждается и ZEC уходят на введённый адрес
 * @param warning за сколько до этого киоск показывает «Вы ещё здесь?»
 * @param check   как часто терминал проверяет брошенные операции
 */
@ConfigurationProperties("terminal.idle")
public record IdleProperties(Duration timeout, Duration warning, Duration check) {

    public IdleProperties {
        if (timeout == null) timeout = Duration.ofSeconds(120);
        if (warning == null) warning = Duration.ofSeconds(30);
        if (check == null) check = Duration.ofSeconds(5);
    }
}
