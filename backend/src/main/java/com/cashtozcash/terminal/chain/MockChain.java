package com.cashtozcash.terminal.chain;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/** Заглушка для mock-кошелька: транзакция «входит в блок» через {@code delay} после первого вопроса о ней. */
public class MockChain implements Chain {

    private final Duration delay;
    private final Map<String, Instant> firstSeen = new ConcurrentHashMap<>();
    private final Map<String, Integer> heights = new ConcurrentHashMap<>();
    private final AtomicInteger nextHeight = new AtomicInteger(1_000_000);

    public MockChain(Duration delay) {
        this.delay = delay;
    }

    @Override
    public Optional<Mined> mined(String txid) {
        Instant seen = firstSeen.computeIfAbsent(txid, t -> Instant.now());
        if (Instant.now().isBefore(seen.plus(delay))) {
            return Optional.empty();
        }
        int height = heights.computeIfAbsent(txid, t -> nextHeight.incrementAndGet());
        return Optional.of(new Mined(height, seen.plus(delay)));
    }
}
