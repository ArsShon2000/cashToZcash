package com.cashtozcash.terminal.transaction.persistence;

import com.cashtozcash.terminal.transaction.domain.TxState;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TransactionNoteRepository extends JpaRepository<TransactionNoteEntity, Long> {
    List<TransactionNoteEntity> findByTransactionIdOrderByIdAsc(UUID transactionId);

    /**
     * Принятые купюры операций в данных состояниях по номиналам: [denominationKzt, count].
     * Для кассеты — состояния после CashInEnd: купюры уже в кассете.
     */
    @Query("select n.denominationKzt, count(n) from TransactionNoteEntity n, TransactionEntity t"
            + " where n.transactionId = t.id and n.accepted = true and t.state in :states"
            + " group by n.denominationKzt order by n.denominationKzt")
    List<Object[]> acceptedByDenomination(@Param("states") Collection<TxState> states);
}
