-- Транзакция терминала: одна сессия клиента у банкомата.
CREATE TABLE transactions (
    id              UUID PRIMARY KEY,
    state           VARCHAR(20)  NOT NULL,
    to_address      VARCHAR(512) NOT NULL,
    amount_kzt      INTEGER      NOT NULL DEFAULT 0,
    rate_kzt_per_zec NUMERIC(20, 4),
    fee_percent     NUMERIC(5, 2),
    amount_zatoshi  BIGINT,
    operation_id    VARCHAR(100),
    txid            VARCHAR(64),
    error           TEXT,
    created_at      TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMP WITH TIME ZONE  NOT NULL DEFAULT now()
);
CREATE INDEX transactions_state_idx ON transactions (state);

-- Каждая принятая или отклонённая купюра.
CREATE TABLE transaction_notes (
    id               BIGSERIAL PRIMARY KEY,
    transaction_id   UUID        NOT NULL REFERENCES transactions (id),
    denomination_kzt INTEGER,
    accepted         BOOLEAN     NOT NULL,
    reason           VARCHAR(200),
    created_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now()
);

-- Журнал переходов состояний и событий (для отладки и демо).
CREATE TABLE transaction_events (
    id             BIGSERIAL PRIMARY KEY,
    transaction_id UUID        NOT NULL REFERENCES transactions (id),
    from_state     VARCHAR(20),
    to_state       VARCHAR(20),
    type           VARCHAR(40) NOT NULL,
    payload        TEXT,          -- JSON строкой
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now()
);
CREATE INDEX transaction_events_tx_idx ON transaction_events (transaction_id);
