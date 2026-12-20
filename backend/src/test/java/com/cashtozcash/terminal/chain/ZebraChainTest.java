package com.cashtozcash.terminal.chain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** ZebraChain против поддельной ноды: ответы в формате Zebra getrawtransaction / getblock. */
class ZebraChainTest {

    final ObjectMapper mapper = new ObjectMapper();
    final Map<String, String> answers = new ConcurrentHashMap<>();
    HttpServer server;
    ZebraChain chain;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            JsonNode req = mapper.readTree(ex.getRequestBody());
            String key = req.get("method").asText() + " " + req.get("params").get(0).asText();
            byte[] body = answers.getOrDefault(key, "{\"error\":{\"code\":-5,\"message\":\"No such transaction\"}}")
                    .getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        server.start();
        chain = new ZebraChain("http://127.0.0.1:" + server.getAddress().getPort(), mapper);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void inMempoolIsNotMinedYet() {
        answers.put("getrawtransaction aa", "{\"result\":{\"hex\":\"00\"}}");
        assertThat(chain.mined("aa")).isEmpty();
    }

    @Test
    void unknownTransactionIsNotMined() {
        assertThat(chain.mined("bb")).isEmpty();
    }

    @Test
    void minedTransactionHasHeightAndBlockTime() {
        answers.put("getrawtransaction cc", "{\"result\":{\"height\":4765149,\"confirmations\":1}}");
        answers.put("getblock 4765149", "{\"result\":{\"height\":4765149,\"time\":1797752802}}");
        Chain.Mined m = chain.mined("cc").orElseThrow();
        assertThat(m.height()).isEqualTo(4765149);
        assertThat(m.blockTime()).isEqualTo(Instant.ofEpochSecond(1797752802));
    }

    @Test
    void otherNodeErrorsAreThrown() {
        answers.put("getrawtransaction dd", "{\"error\":{\"code\":-1,\"message\":\"busy\"}}");
        assertThatThrownBy(() -> chain.mined("dd")).hasMessageContaining("busy");
    }
}
