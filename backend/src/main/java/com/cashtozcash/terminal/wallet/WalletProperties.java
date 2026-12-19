package com.cashtozcash.terminal.wallet;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Настройки {@code terminal.wallet.*} из application.yml.
 * Аккаунт кошелька задаётся UUID ({@code account-uuid}) или, если UUID пуст, ищется по имени ({@code account-name}).
 */
@ConfigurationProperties("terminal.wallet")
public record WalletProperties(
        @DefaultValue("mock") String mode,
        String rpcUrl,
        String rpcUser,
        String rpcPassword,
        String accountUuid,
        @DefaultValue("terminal") String accountName,
        @DefaultValue("orchard") String fundSource,
        @DefaultValue("120s") Duration sendTimeout) {
}
