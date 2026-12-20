package com.cashtozcash.terminal.chain;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Нода Zebra по JSON-RPC (без авторизации, только 127.0.0.1): {@code getrawtransaction txid 1} отдаёт {@code height},
 * когда транзакция в блоке, а {@code getblock height 1} — время блока.
 */
public class ZebraChain implements Chain {

    /** Zebra: «нет такой транзакции ни в мемпуле, ни в цепочке». */
    private static final int NOT_FOUND = -5;

    private final URI url;
    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    public ZebraChain(String url, ObjectMapper mapper) {
        this.url = URI.create(url);
        this.mapper = mapper;
    }

    @Override
    public Optional<Mined> mined(String txid) {
        JsonNode tx = call("getrawtransaction", txid, 1);
        if (tx == null || !tx.hasNonNull("height") || tx.get("height").asInt() <= 0) {
            return Optional.empty();
        }
        int height = tx.get("height").asInt();
        JsonNode block = call("getblock", String.valueOf(height), 1);
        Instant time = block != null && block.hasNonNull("time")
                ? Instant.ofEpochSecond(block.get("time").asLong())
                : Instant.now();
        return Optional.of(new Mined(height, time));
    }

    /** Результат метода; null — нода такой транзакции не знает. */
    private JsonNode call(String method, Object... params) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("jsonrpc", "2.0");
        body.put("id", 1);
        body.put("method", method);
        body.put("params", List.of(params));
        try {
            HttpRequest request = HttpRequest.newBuilder(url)
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(body)))
                    .build();
            JsonNode json = mapper.readTree(http.send(request, HttpResponse.BodyHandlers.ofByteArray()).body());
            JsonNode error = json.get("error");
            if (error != null && !error.isNull()) {
                if (error.path("code").asInt() == NOT_FOUND) {
                    return null;
                }
                throw new IllegalStateException("zebra " + method + ": " + error.path("message").asText());
            }
            return json.get("result");
        } catch (IOException e) {
            throw new IllegalStateException("zebra " + method + ": " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted", e);
        }
    }
}
