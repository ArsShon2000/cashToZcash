package com.cashtozcash.terminal.wallet;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Настройки {@code terminal.wallet.*} из application.yml. */
@ConfigurationProperties("terminal.wallet")
public record WalletProperties(
        @DefaultValue("mock") String mode,
        String rpcUrl,
        String rpcUser,
        String rpcPassword,
        String accountUuid,
        @DefaultValue("orchard") String fundSource,
        @DefaultValue("120s") Duration sendTimeout) {
}
