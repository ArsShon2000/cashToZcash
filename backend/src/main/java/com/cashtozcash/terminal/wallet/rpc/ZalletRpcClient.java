package com.cashtozcash.terminal.wallet.rpc;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/** Низкоуровневый JSON-RPC 2.0 клиент к zallet (HTTP + basic auth). */
public class ZalletRpcClient {

    private final URI url;
    private final String authHeader;
    private final Duration timeout;
    private final ObjectMapper mapper;
    private final HttpClient http;
    private final AtomicLong ids = new AtomicLong();

    public ZalletRpcClient(String url, String user, String password, Duration timeout, ObjectMapper mapper) {
        this.url = URI.create(url);
        this.authHeader = "Basic " + Base64.getEncoder()
                .encodeToString((user + ":" + password).getBytes(StandardCharsets.UTF_8));
        this.timeout = timeout;
        this.mapper = mapper;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    }

    /** Вызвать метод и вернуть {@code result}. Ошибка zallet превращается в {@link ZalletRpcException}. */
    public JsonNode call(String method, Object... params) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("jsonrpc", "2.0");
        body.put("id", ids.incrementAndGet());
        body.put("method", method);
        body.put("params", List.of(params));
        try {
            HttpRequest request = HttpRequest.newBuilder(url)
                    .timeout(timeout)
                    .header("Content-Type", "application/json")
                    .header("Authorization", authHeader)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(mapper.writeValueAsBytes(body)))
                    .build();
            HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 401) {
                throw new ZalletRpcException(0, "zallet RPC: wrong user or password (HTTP 401)");
            }
            JsonNode json = mapper.readTree(response.body());
            JsonNode error = json.get("error");
            if (error != null && !error.isNull()) {
                throw new ZalletRpcException(error.path("code").asInt(), error.path("message").asText());
            }
            return json.get("result");
        } catch (IOException e) {
            throw new ZalletRpcException("zallet RPC " + method + " failed: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ZalletRpcException("zallet RPC " + method + " interrupted", e);
        }
    }
}
