package com.cashtozcash.terminal.chain;

import java.time.Instant;
import java.util.Optional;

/** Что сеть знает о транзакции: вошла ли она в блок. */
public interface Chain {

    /** Транзакция в блоке {@code height}, время блока {@code blockTime} (по часам майнера). */
    record Mined(int height, Instant blockTime) {}

    /**
     * @return блок, если транзакция уже в цепочке; пусто — ещё в мемпуле или нода её не знает
     * @throws RuntimeException нода не отвечает
     */
    Optional<Mined> mined(String txid);
}
