package com.cashtozcash.terminal.transaction.persistence;

import com.cashtozcash.terminal.transaction.domain.TxState;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface TransactionRepository extends JpaRepository<TransactionEntity, UUID> {

    /**
     * Атомарный переход from → to: 1 — перешли, 0 — состояние уже другое.
     * Защита от двойной отправки: CASH_COMMITTED → SENDING пройдёт ровно один раз.
     */
    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update TransactionEntity t set t.state = :to, t.updatedAt = :now where t.id = :id and t.state = :from")
    int transition(@Param("id") UUID id, @Param("from") TxState from, @Param("to") TxState to, @Param("now") Instant now);

    boolean existsByStateIn(Collection<TxState> states);

    Optional<TransactionEntity> findFirstByStateInOrderByCreatedAtDesc(Collection<TxState> states);

    /** Отправленные, но ещё не попавшие в блок транзакции (для ConfirmationWatcher). */
    List<TransactionEntity> findByStateAndMinedHeightIsNullAndTxidIsNotNullAndUpdatedAtAfter(TxState state, Instant after);

    /** Последние операции (для админки). */
    List<TransactionEntity> findAllByOrderByCreatedAtDesc(Pageable page);

    List<TransactionEntity> findByStateInOrderByCreatedAtDesc(Collection<TxState> states, Pageable page);

    /** Число операций и сумма внесённого по состояниям: [state, count, sumKzt, sumFeeKzt, sumZatoshi]. */
    @Query("select t.state, count(t), coalesce(sum(t.amountKzt), 0), coalesce(sum(t.feeKzt), 0), coalesce(sum(t.amountZatoshi), 0)"
            + " from TransactionEntity t group by t.state")
    List<Object[]> statsByState();
}
