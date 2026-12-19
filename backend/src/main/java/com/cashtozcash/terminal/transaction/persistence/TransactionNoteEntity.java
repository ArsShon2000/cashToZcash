package com.cashtozcash.terminal.transaction.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Одна купюра операции: принята или отклонена. */
@Entity
@Table(name = "transaction_notes")
public class TransactionNoteEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transaction_id", nullable = false)
    private UUID transactionId;

    @Column(name = "denomination_kzt")
    private Integer denominationKzt;

    @Column(nullable = false)
    private boolean accepted;

    @Column(length = 200)
    private String reason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected TransactionNoteEntity() {
    }

    public TransactionNoteEntity(UUID transactionId, Integer denominationKzt, boolean accepted, String reason) {
        this.transactionId = transactionId;
        this.denominationKzt = denominationKzt;
        this.accepted = accepted;
        this.reason = reason == null || reason.length() <= 200 ? reason : reason.substring(0, 200);
        this.createdAt = Instant.now();
    }

    public Integer getDenominationKzt() { return denominationKzt; }
    public boolean isAccepted() { return accepted; }
    public String getReason() { return reason; }
}
