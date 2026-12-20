package com.cashtozcash.terminal.transaction.persistence;

import com.cashtozcash.terminal.rate.Quote;
import com.cashtozcash.terminal.transaction.domain.TxState;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Строка таблицы transactions (db/migration/V1__init.sql). */
@Entity
@Table(name = "transactions")
public class TransactionEntity {

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TxState state;

    @Column(name = "to_address", nullable = false, length = 512)
    private String toAddress;

    @Column(name = "amount_kzt", nullable = false)
    private int amountKzt;

    @Column(name = "rate_kzt_per_zec", precision = 20, scale = 4)
    private BigDecimal rateKztPerZec;

    @Column(name = "fee_percent", precision = 5, scale = 2)
    private BigDecimal feePercent;

    @Column(name = "fee_kzt")
    private Integer feeKzt;

    @Column(name = "rate_source", length = 40)
    private String rateSource;

    /** Лимит операции на момент начала, ₸ (по балансу кошелька). null — старые операции, лимит из настроек. */
    @Column(name = "max_amount_kzt")
    private Integer maxAmountKzt;

    /** Блок, в который вошла отправленная транзакция; null — ещё не вошла. */
    @Column(name = "mined_height")
    private Integer minedHeight;

    /** Время этого блока (по часам майнера). */
    @Column(name = "mined_at")
    private Instant minedAt;

    @Column(name = "amount_zatoshi")
    private Long amountZatoshi;

    @Column(length = 64)
    private String txid;

    @Column
    private String error;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected TransactionEntity() {
    }

    public TransactionEntity(UUID id, String toAddress) {
        this.id = id;
        this.toAddress = toAddress;
        this.state = TxState.CREATED;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }

    public void addKzt(int kzt) { amountKzt += kzt; }
    public void setAmountKzt(int kzt) { amountKzt = kzt; }
    /** Зафиксировать курс, комиссию и сумму к выдаче в момент подтверждения. */
    public void lockPayout(Quote q) {
        rateKztPerZec = q.rate().kztPerZec();
        rateSource = q.rate().source();
        feePercent = q.feePercent();
        feeKzt = q.feeKzt();
        amountZatoshi = q.amountZatoshi();
    }
    public void complete(String txid) { state = TxState.COMPLETED; this.txid = txid; }
    public void fail(String error) { state = TxState.FAILED; this.error = error; }
    public void setState(TxState state) { this.state = state; }
    public void setMaxAmountKzt(Integer kzt) { maxAmountKzt = kzt; }
    public Integer getMaxAmountKzt() { return maxAmountKzt; }
    public void mined(int height, Instant at) { minedHeight = height; minedAt = at; }
    public Integer getMinedHeight() { return minedHeight; }
    public Instant getMinedAt() { return minedAt; }

    public UUID getId() { return id; }
    public TxState getState() { return state; }
    public String getToAddress() { return toAddress; }
    public int getAmountKzt() { return amountKzt; }
    public BigDecimal getRateKztPerZec() { return rateKztPerZec; }
    public Long getAmountZatoshi() { return amountZatoshi; }
    public BigDecimal getFeePercent() { return feePercent; }
    public Integer getFeeKzt() { return feeKzt; }
    public String getRateSource() { return rateSource; }
    public String getTxid() { return txid; }
    public String getError() { return error; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
