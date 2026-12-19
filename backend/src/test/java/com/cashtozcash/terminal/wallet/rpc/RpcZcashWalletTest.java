package com.cashtozcash.terminal.wallet.rpc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cashtozcash.terminal.wallet.WalletNotReadyException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Проверяет, что RpcZcashWallet шлёт правильные RPC-запросы и правильно читает ответы. Без настоящего zallet. */
class RpcZcashWalletTest {

    static final String ACCOUNT = "fdbe363b-2893-4c05-a9a8-2df82611b1b5";
    static final String UA = "utest1ggzm6y0ysftdgv2239d2x5l7s083exq2gjkkngqtufv38d52e6j0yu877l5z74ejd9nvx8qcy5ak2q83yrtc04chzxxr88285nhhssnlwmlfzpnv3hgcuqlyyf7wgtx5x4dteutsprsra6yqy09degm3quxrrpel4tct2lkh40kxdpx8kkn9yxh62967rp4n8mzlyj7g782xjy4tupv";

    final ObjectMapper mapper = new ObjectMapper();
    final Map<String, String> responses = new HashMap<>();   // method -> JSON for "result"/"error"
    final List<JsonNode> requests = new ArrayList<>();
    HttpServer server;
    RpcZcashWallet wallet;
    RpcZcashWallet byName;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            JsonNode req = mapper.readTree(exchange.getRequestBody());
            requests.add(req);
            String fragment = responses.getOrDefault(req.get("method").asText(),
                    "\"error\":{\"code\":-32601,\"message\":\"Method not found\"}");
            byte[] body = ("{\"jsonrpc\":\"2.0\",\"id\":" + req.get("id") + "," + fragment + "}")
                    .getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        var client = new ZalletRpcClient("http://127.0.0.1:" + server.getAddress().getPort(),
                "terminal", "secret", Duration.ofSeconds(5), mapper);
        wallet = new RpcZcashWallet(client, ACCOUNT, "terminal", "orchard");
        byName = new RpcZcashWallet(client, null, "terminal", "orchard");
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void unifiedAddressWithOrchardIsValid() {
        responses.put("z_listunifiedreceivers", "\"result\":{\"orchard\":\"utest1...\"}");
        assertThat(wallet.isValidAddress(UA)).isTrue();
        assertThat(requests.get(0).get("method").asText()).isEqualTo("z_listunifiedreceivers");
    }

    @Test
    void unifiedAddressWithOnlyTransparentReceiverIsRejected() {
        responses.put("z_listunifiedreceivers", "\"result\":{\"p2pkh\":\"tm...\"}");
        assertThat(wallet.isValidAddress(UA)).isFalse();
    }

    @Test
    void invalidAddressIsRejected() {
        responses.put("z_listunifiedreceivers", "\"error\":{\"code\":-5,\"message\":\"Invalid address\"}");
        assertThat(wallet.isValidAddress("utest1broken")).isFalse();
        assertThat(wallet.isValidAddress("")).isFalse();
    }

    @Test
    void transparentAddressUsesValidateaddress() {
        responses.put("validateaddress", "\"result\":{\"isvalid\":true}");
        assertThat(wallet.isValidAddress("tmBsTi2xWTjUdEXnuTceL7fecEQKeWaPDJd")).isTrue();
        assertThat(requests.get(0).get("method").asText()).isEqualTo("validateaddress");
    }

    @Test
    void balanceSumsAllPools() {
        responses.put("z_getbalanceforaccount",
                "\"result\":{\"pools\":{\"orchard\":{\"valueZat\":12500000},\"transparent\":{\"valueZat\":100}},\"minimum_confirmations\":1}");
        assertThat(wallet.spendableBalanceZatoshi()).isEqualTo(12_500_100L);
        JsonNode params = requests.get(0).get("params");
        assertThat(params.get(0).asText()).isEqualTo(ACCOUNT);
        assertThat(params.get(1).asInt()).isEqualTo(1);
    }

    @Test
    void notSyncedWalletThrowsWalletNotReady() {
        responses.put("z_getbalanceforaccount",
                "\"error\":{\"code\":-10,\"message\":\"Wallet is still catching up\"}");
        assertThatThrownBy(() -> wallet.spendableBalanceZatoshi()).isInstanceOf(WalletNotReadyException.class);
    }

    @Test
    void sendToUnifiedAddressBuildsShieldedRequest() {
        responses.put("z_sendfromaccount", "\"result\":{\"txid\":\"abc123\"}");

        String txid = wallet.send(UA, 1_234_567L, "Cash->ZEC");

        assertThat(txid).isEqualTo("abc123");
        JsonNode params = requests.get(0).get("params");
        assertThat(params.get(0).asText()).isEqualTo(ACCOUNT);
        assertThat(params.get(1).asText()).isEqualTo("orchard");
        JsonNode recipient = params.get(2).get(0);
        assertThat(recipient.get("address").asText()).isEqualTo(UA);
        assertThat(recipient.get("amount").decimalValue()).isEqualByComparingTo("0.01234567");
        assertThat(recipient.get("memo").asText()).isEqualTo("436173682d3e5a4543");
        assertThat(params.get(3).asInt()).isEqualTo(1);
        assertThat(params.get(4).asText()).isEqualTo("AllowRevealedAmounts");
    }

    @Test
    void sendToTransparentAddressDropsMemoAndAllowsRevealedRecipient() {
        responses.put("z_sendfromaccount", "\"result\":\"def456\"");

        assertThat(wallet.send("tmBsTi2xWTjUdEXnuTceL7fecEQKeWaPDJd", 100_000L, "memo")).isEqualTo("def456");

        JsonNode params = requests.get(0).get("params");
        assertThat(params.get(2).get(0).has("memo")).isFalse();
        assertThat(params.get(4).asText()).isEqualTo("AllowRevealedRecipients");
    }

    @Test
    void sendRejectsNonPositiveAmount() {
        assertThatThrownBy(() -> wallet.send(UA, 0, null)).isInstanceOf(IllegalArgumentException.class);
        assertThat(requests).isEmpty();
    }

    @Test
    void accountIsFoundByNameAndCached() {
        responses.put("z_listaccounts",
                "\"result\":[{\"name\":\"other\",\"account_uuid\":\"aaa\"},{\"name\":\"terminal\",\"account_uuid\":\"new-uuid\"}]");
        responses.put("z_getbalanceforaccount", "\"result\":{\"pools\":{\"orchard\":{\"valueZat\":5}}}");

        assertThat(byName.spendableBalanceZatoshi()).isEqualTo(5);
        assertThat(byName.spendableBalanceZatoshi()).isEqualTo(5);

        assertThat(requests.stream().filter(r -> r.get("method").asText().equals("z_listaccounts"))).hasSize(1);
        assertThat(requests.get(1).get("params").get(0).asText()).isEqualTo("new-uuid");
    }

    @Test
    void missingAccountMeansWalletNotReady() {
        responses.put("z_listaccounts", "\"result\":[]");
        assertThatThrownBy(() -> byName.spendableBalanceZatoshi()).isInstanceOf(WalletNotReadyException.class)
                .hasMessageContaining("terminal");
    }

    @Test
    void zatoshiConversionIsExact() {
        assertThat(RpcZcashWallet.zatoshiToZec(1)).isEqualByComparingTo("0.00000001");
        assertThat(RpcZcashWallet.zatoshiToZec(12_500_000)).isEqualByComparingTo("0.125");
    }
}
