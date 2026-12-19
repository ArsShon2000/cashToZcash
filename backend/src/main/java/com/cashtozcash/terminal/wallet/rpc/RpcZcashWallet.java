package com.cashtozcash.terminal.wallet.rpc;

import com.cashtozcash.terminal.wallet.WalletNotReadyException;
import com.cashtozcash.terminal.wallet.ZcashWallet;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Кошелёк терминала поверх zallet RPC (проверено на 0.1.0-beta.5).
 *
 * <ul>
 *   <li>Проверка адреса: {@code validateaddress} понимает только прозрачные адреса,
 *       поэтому unified-адреса проверяются через {@code z_listunifiedreceivers}.</li>
 *   <li>Отправка: {@code z_sendfromaccount} — синхронно, сразу возвращает txid.</li>
 * </ul>
 */
public class RpcZcashWallet implements ZcashWallet {

    static final int RPC_WALLET_NOT_SYNCED = -10;
    private static final int MIN_CONF = 1;

    private final ZalletRpcClient rpc;
    private final String configuredUuid;
    private final String accountName;
    private volatile String resolvedUuid;
    private final String fundSource;

    /**
     * @param accountUuid UUID аккаунта zallet; если пусто — аккаунт ищется по {@code accountName} при первом обращении
     *                    (UUID меняется при восстановлении кошелька, имя — нет)
     */
    public RpcZcashWallet(ZalletRpcClient rpc, String accountUuid, String accountName, String fundSource) {
        this.rpc = rpc;
        this.configuredUuid = accountUuid == null || accountUuid.isBlank() ? null : accountUuid.trim();
        this.accountName = accountName;
        this.fundSource = fundSource;
    }

    @Override
    public boolean isValidAddress(String address) {
        if (address == null || address.isBlank()) {
            return false;
        }
        String a = address.trim();
        try {
            if (isTransparent(a)) {
                return rpc.call("validateaddress", a).path("isvalid").asBoolean(false);
            }
            JsonNode receivers = rpc.call("z_listunifiedreceivers", a);
            // Нужен хотя бы один shielded-получатель: только прозрачный UA нам не подходит.
            return receivers != null && (receivers.has("orchard") || receivers.has("sapling"));
        } catch (ZalletRpcException e) {
            if (e.code() == 0) {
                throw e; // нет связи с кошельком — это не «неверный адрес»
            }
            return false; // -5 Invalid address, -8 not a unified address (Sapling и т.п.)
        }
    }

    @Override
    public long spendableBalanceZatoshi() {
        JsonNode result = withSyncCheck(() -> rpc.call("z_getbalanceforaccount", account(), MIN_CONF));
        return sumPools(result);
    }

    @Override
    public String send(String toAddress, long amountZatoshi, String memo) {
        if (amountZatoshi <= 0) {
            throw new IllegalArgumentException("amount must be positive: " + amountZatoshi);
        }
        String to = toAddress.trim();
        boolean transparent = isTransparent(to);

        Map<String, Object> recipient = new LinkedHashMap<>();
        recipient.put("address", to);
        recipient.put("amount", zatoshiToZec(amountZatoshi));
        if (memo != null && !memo.isEmpty() && !transparent) {
            recipient.put("memo", HexFormat.of().formatHex(memo.getBytes(StandardCharsets.UTF_8)));
        }
        // На прозрачный адрес получатель виден в блокчейне — это нужно явно разрешить.
        String privacyPolicy = transparent ? "AllowRevealedRecipients" : "AllowRevealedAmounts";

        JsonNode result = withSyncCheck(() ->
                rpc.call("z_sendfromaccount", account(), fundSource, List.of(recipient), MIN_CONF, privacyPolicy));
        String txid = result.isTextual() ? result.asText() : result.path("txid").asText(null);
        if (txid == null || txid.isBlank()) {
            throw new ZalletRpcException(0, "z_sendfromaccount returned no txid: " + result);
        }
        return txid;
    }

    /** UUID аккаунта: из конфига или найденный по имени через z_listaccounts (кэшируется). */
    public String account() {
        if (configuredUuid != null) {
            return configuredUuid;
        }
        String uuid = resolvedUuid;
        if (uuid != null) {
            return uuid;
        }
        JsonNode accounts = rpc.call("z_listaccounts");
        for (JsonNode a : accounts) {
            if (accountName.equals(a.path("name").asText())) {
                resolvedUuid = a.path("account_uuid").asText();
                return resolvedUuid;
            }
        }
        throw new WalletNotReadyException("в кошельке нет аккаунта «" + accountName + "» (его ещё не восстановили?)");
    }

    static boolean isTransparent(String address) {
        return address.startsWith("tm") || address.startsWith("t1") || address.startsWith("t3") || address.startsWith("t2");
    }

    static BigDecimal zatoshiToZec(long zatoshi) {
        return BigDecimal.valueOf(zatoshi).movePointLeft(8);
    }

    /**
     * Сумма по пулам. Формат как у zcashd: {@code {"pools":{"orchard":{"valueZat":N}, …}}}.
     * Если zallet отдаёт только {@code value} в ZEC — пересчитываем.
     */
    static long sumPools(JsonNode result) {
        JsonNode pools = result.has("pools") ? result.get("pools") : result;
        long total = 0;
        for (var it = pools.fields(); it.hasNext(); ) {
            JsonNode pool = it.next().getValue();
            if (pool.has("valueZat")) {
                total += pool.get("valueZat").asLong();
            } else if (pool.has("value")) {
                total += new BigDecimal(pool.get("value").asText()).movePointRight(8).longValueExact();
            }
        }
        return total;
    }

    private static JsonNode withSyncCheck(java.util.function.Supplier<JsonNode> call) {
        try {
            return call.get();
        } catch (ZalletRpcException e) {
            if (e.code() == RPC_WALLET_NOT_SYNCED) {
                throw new WalletNotReadyException(e.getMessage());
            }
            throw e;
        }
    }
}
