package com.cashtozcash.terminal.wallet.rpc;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;

/** /actuator/health → components.zallet: связь с кошельком и насколько он догнал ноду. */
public class ZalletHealthIndicator implements HealthIndicator {

    private final ZalletRpcClient rpc;

    public ZalletHealthIndicator(ZalletRpcClient rpc) {
        this.rpc = rpc;
    }

    @Override
    public Health health() {
        try {
            JsonNode s = rpc.call("getwalletstatus");
            long node = s.path("node_tip").path("height").asLong();
            long wallet = s.path("wallet_tip").path("height").asLong();
            return Health.up()
                    .withDetail("nodeTip", node)
                    .withDetail("walletTip", wallet)
                    .withDetail("synced", node > 0 && node - wallet <= 2)
                    .build();
        } catch (ZalletRpcException e) {
            return Health.down().withDetail("error", e.getMessage()).build();
        }
    }
}
