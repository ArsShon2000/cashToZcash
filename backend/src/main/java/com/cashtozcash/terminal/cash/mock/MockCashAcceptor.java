package com.cashtozcash.terminal.cash.mock;

import com.cashtozcash.terminal.cash.CashAcceptor;
import com.cashtozcash.terminal.cash.CashDeviceException;
import com.cashtozcash.terminal.cash.CashEventListener;
import java.util.Set;
import java.util.UUID;

/** Имитация купюроприёмника без C++ сервиса: купюры «вставляются» вызовом {@link #insert}. Номиналы как у Арса. */
public class MockCashAcceptor implements CashAcceptor {

    public static final Set<Integer> DENOMINATIONS = Set.of(1000, 2000, 5000, 10000);

    private UUID txId;
    private CashEventListener listener;
    private int escrow;
    private boolean jammed;

    @Override
    public synchronized void startCashIn(UUID tx, CashEventListener l) {
        if (txId != null) {
            throw new CashDeviceException("Приём купюр уже открыт (cashInActive)");
        }
        txId = tx;
        listener = l;
        escrow = 0;
        jammed = false;
    }

    @Override
    public synchronized int endCashIn(UUID tx) {
        require(tx);
        if (jammed) {
            throw new CashDeviceException("CashInEnd: hardwareError");
        }
        int deposited = escrow;
        txId = null;
        return deposited;
    }

    @Override
    public synchronized void rollback(UUID tx) {
        require(tx);
        txId = null;
        escrow = 0;
        jammed = false;
    }

    public synchronized void insert(UUID tx, int denominationKzt) {
        require(tx);
        if (jammed) {
            throw new CashDeviceException("устройство заклинило — верните купюры");
        }
        if (DENOMINATIONS.contains(denominationKzt)) {
            escrow += denominationKzt;
            listener.noteAccepted(tx, denominationKzt);
        } else {
            listener.noteRejected(tx, "купюра не распознана или номинал не принимается");
        }
    }

    public synchronized void insertCounterfeit(UUID tx) {
        require(tx);
        listener.noteRejected(tx, "купюра не прошла проверку подлинности");
    }

    public synchronized void jam(UUID tx) {
        require(tx);
        jammed = true;
        listener.deviceError(tx, "ошибка при приёме купюры: otherNoteError");
    }

    private void require(UUID tx) {
        if (txId == null || !txId.equals(tx)) {
            throw new CashDeviceException("Приём купюр для операции " + tx + " не открыт");
        }
    }
}
