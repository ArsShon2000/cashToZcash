package com.cashtozcash.terminal.transaction.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Журнал шагов операции с точным временем — из него строится таймлайн задержек. */
@Entity
@Table(name = "transaction_events")
public class TransactionEventEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transaction_id", nullable = false)
    private UUID transactionId;

    @Column(name = "from_state", length = 20)
    private String fromState;

    @Column(name = "to_state", length = 20)
    private String toState;

    @Column(nullable = false, length = 40)
    private String type;

    @Column
    private String payload;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected TransactionEventEntity() {
    }

    public TransactionEventEntity(UUID transactionId, String fromState, String toState, String type, String payload, Instant at) {
        this.transactionId = transactionId;
        this.fromState = fromState;
        this.toState = toState;
        this.type = type;
        this.payload = payload;
        this.createdAt = at;
    }

    public String getType() { return type; }
    public String getToState() { return toState; }
    public String getPayload() { return payload; }
    public Instant getCreatedAt() { return createdAt; }
}
