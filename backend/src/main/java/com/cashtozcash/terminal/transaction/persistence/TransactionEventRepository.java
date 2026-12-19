package com.cashtozcash.terminal.transaction.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransactionEventRepository extends JpaRepository<TransactionEventEntity, Long> {
    List<TransactionEventEntity> findByTransactionIdOrderByIdAsc(UUID transactionId);
}
