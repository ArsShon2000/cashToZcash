package com.cashtozcash.terminal.transaction.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TransactionNoteRepository extends JpaRepository<TransactionNoteEntity, Long> {
    List<TransactionNoteEntity> findByTransactionIdOrderByIdAsc(UUID transactionId);
}
