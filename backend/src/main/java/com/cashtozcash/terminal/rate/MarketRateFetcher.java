package com.cashtozcash.terminal.rate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Рыночный курс ZEC в тенге. Сначала CoinGecko (сразу ZEC/KZT), если не вышло — Binance ZEC/USDT × курс USD
 * Национального банка РК. Используются только публичные данные, никаких сведений о клиентах не отправляется.
 */
public class MarketRateFetcher {

    private static final Logger log = LoggerFactory.getLogger(MarketRateFetcher.class);
    private static final String UA = "cash-to-zec-terminal/0.1";
    private static final Pattern NBK_USD =
            Pattern.compile("<title>USD</title>.*?<description>([0-9.]+)</description>", Pattern.DOTALL);

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final ObjectMapper mapper;

    public MarketRateFetcher(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    public Optional<Rate> fetch() {
        try {
            JsonNode j = mapper.readTree(get("https://api.coingecko.com/api/v3/simple/price?ids=zcash&vs_currencies=kzt"));
            BigDecimal kzt = j.path("zcash").path("kzt").decimalValue();
            if (kzt.signum() > 0) {
                return Optional.of(new Rate(kzt, "coingecko", Instant.now(), false));
            }
        } catch (Exception e) {
            log.warn("CoinGecko rate failed: {}", e.toString());
        }
        try {
            JsonNode b = mapper.readTree(get("https://api.binance.com/api/v3/ticker/price?symbol=ZECUSDT"));
            BigDecimal zecUsd = new BigDecimal(b.path("price").asText());
            Matcher m = NBK_USD.matcher(get("https://nationalbank.kz/rss/rates_all.xml"));
            if (m.find() && zecUsd.signum() > 0) {
                BigDecimal usdKzt = new BigDecimal(m.group(1));
                return Optional.of(new Rate(zecUsd.multiply(usdKzt).setScale(2, RoundingMode.HALF_UP),
                        "binance×nbk", Instant.now(), false));
            }
        } catch (Exception e) {
            log.warn("Binance/NBK rate failed: {}", e.toString());
        }
        return Optional.empty();
    }

    private String get(String url) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(6))
                .header("User-Agent", UA).GET().build();
        HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() != 200) {
            throw new IllegalStateException(url + " -> HTTP " + res.statusCode());
        }
        return res.body();
    }
}
