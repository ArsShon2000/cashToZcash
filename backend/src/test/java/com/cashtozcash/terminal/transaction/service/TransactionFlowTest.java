package com.cashtozcash.terminal.transaction.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.cashtozcash.terminal.cash.mock.MockCashAcceptor;
import com.cashtozcash.terminal.common.ApiException;
import com.cashtozcash.terminal.transaction.domain.TxState;
import com.cashtozcash.terminal.transaction.persistence.TransactionEntity;
import com.cashtozcash.terminal.transaction.persistence.TransactionEventEntity;
import com.cashtozcash.terminal.transaction.persistence.TransactionRepository;
import com.cashtozcash.terminal.wallet.WalletNotReadyException;
import com.cashtozcash.terminal.wallet.ZcashWallet;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** Сценарии операции на mock-купюроприёмнике и mock-кошельке. Выдача ZEC синхронная (terminal.payout.async=false). */
@SpringBootTest
@ActiveProfiles("test")
class TransactionFlowTest {

    static final String UA = "utest1ggzm6y0ysftdgv2239d2x5l7s083exq2gjkkngqtufv38d52e6j0yu877l5z74ejd9nvx8qcy5ak2q83yrtc04chzxxr88285nhhssnlwmlfzpnv3hgcuqlyyf7wgtx5x4dteutsprsra6yqy09degm3quxrrpel4tct2lkh40kxdpx8kkn9yxh62967rp4n8mzlyj7g782xjy4tupv";

    @Autowired TransactionService service;
    @Autowired TransactionRepository txs;
    @Autowired MockCashAcceptor cash;
    @Autowired ConfirmationWatcher watcher;
    @MockitoSpyBean ZcashWallet wallet;

    @AfterEach
    void closeOpenOperations() {
        for (TransactionEntity t : txs.findAll()) {
            if (t.getState() == TxState.ACCEPTING || t.getState() == TxState.CREATED) {
                service.cancel(t.getId());
            }
        }
        reset(wallet);
    }

    @Test
    void notesThenConfirmSendsZecOnce() {
        UUID id = service.create(UA).getId();
        assertThat(service.get(id).getState()).isEqualTo(TxState.ACCEPTING);

        cash.insert(id, 5000);
        cash.insertCounterfeit(id);
        cash.insert(id, 2000);
        TransactionEntity done = service.confirm(id);

        assertThat(done.getState()).isEqualTo(TxState.COMPLETED);
        assertThat(done.getAmountKzt()).isEqualTo(7000);
        assertThat(done.getFeeKzt()).isEqualTo(210);                 // комиссия 3 %
        assertThat(done.getAmountZatoshi()).isEqualTo(4_526_666L);   // (7 000 − 210) ₸ по 150 000 ₸/ZEC
        assertThat(done.getRateSource()).isEqualTo("fixed");
        assertThat(done.getTxid()).matches("[0-9a-f]{64}");
        verify(wallet, times(1)).send(eq(UA), eq(4_526_666L), anyString());
        assertThat(types(id)).containsExactly("CREATED", "CASH_IN_STARTED", "NOTE_ACCEPTED", "NOTE_REJECTED",
                "NOTE_ACCEPTED", "CASH_COMMITTED", "SENDING", "DONE");

        service.payout(id);                                            // повторная выдача ничего не делает
        verify(wallet, times(1)).send(anyString(), anyLong(), anyString());
    }

    @Test
    void invalidAddressIsRefused() {
        assertThatThrownBy(() -> service.create("t1Hsc1LR8yKnbbe3twRp88p6vFfC5t7DLbs"))
                .isInstanceOf(ApiException.class).hasMessageContaining("testnet");
    }

    @Test
    void onlyOneOperationAtATime() {
        service.create(UA);
        assertThatThrownBy(() -> service.create(UA)).isInstanceOf(ApiException.class).hasMessageContaining("занят");
    }

    @Test
    void confirmWithoutCashIsRefusedAndCancelReturnsToClient() {
        UUID id = service.create(UA).getId();
        assertThatThrownBy(() -> service.confirm(id)).isInstanceOf(ApiException.class).hasMessageContaining("ни одной");

        cash.insert(id, 1000);
        assertThat(service.cancel(id).getState()).isEqualTo(TxState.ROLLED_BACK);
        assertThat(types(id)).endsWith("ROLLED_BACK");
        verify(wallet, never()).send(anyString(), anyLong(), anyString());
    }

    @Test
    void overLimitCannotBeConfirmed() {
        UUID id = service.create(UA).getId();
        for (int i = 0; i < 6; i++) {
            cash.insert(id, 10000);
        }
        assertThat(types(id)).contains("LIMIT_EXCEEDED");
        assertThatThrownBy(() -> service.confirm(id)).isInstanceOf(ApiException.class).hasMessageContaining("лимит");
        assertThat(service.get(id).getState()).isEqualTo(TxState.ACCEPTING);
    }

    @Test
    void jamKeepsCashInEscrowUntilRollback() {
        UUID id = service.create(UA).getId();
        cash.insert(id, 1000);
        cash.jam(id);
        assertThatThrownBy(() -> service.confirm(id)).isInstanceOf(ApiException.class).hasMessageContaining("Вернуть купюры");
        assertThat(service.get(id).getState()).isEqualTo(TxState.ACCEPTING);
        assertThat(service.cancel(id).getState()).isEqualTo(TxState.ROLLED_BACK);
        verify(wallet, never()).send(anyString(), anyLong(), anyString());
    }

    @Test
    void walletFailureMarksOperationFailedAndKeepsCashRecorded() {
        doThrow(new WalletNotReadyException("catching up")).when(wallet).send(anyString(), anyLong(), anyString());
        UUID id = service.create(UA).getId();
        cash.insert(id, 2000);

        TransactionEntity t = service.confirm(id);

        assertThat(t.getState()).isEqualTo(TxState.FAILED);
        assertThat(t.getError()).contains("синхронизируется");
        assertThat(t.getAmountKzt()).isEqualTo(2000);
        assertThat(types(id)).endsWith("SENDING", "ERROR");
    }

    // ------------------------------------------------------------------ подтверждение в блоке (mock-нода: сразу)

    @Test
    void sentTransactionGetsMinedOnce() {
        UUID id = service.create(UA).getId();
        cash.insert(id, 5000);
        service.confirm(id);
        assertThat(service.get(id).getMinedHeight()).isNull();

        watcher.check();
        TransactionEntity t = service.get(id);
        assertThat(t.getMinedHeight()).isNotNull().isGreaterThan(1_000_000);
        assertThat(t.getMinedAt()).isNotNull();
        assertThat(types(id)).endsWith("DONE", "MINED");
        assertThat(payload(id, "MINED")).contains("\"height\":" + t.getMinedHeight()).contains("secondsFromConfirm");

        watcher.check();                                               // второй раз ничего не пишет
        assertThat(types(id).stream().filter("MINED"::equals)).hasSize(1);
    }

    @Test
    void timeToBlockIgnoresMinerClockUnlessSeenMuchLater() {
        Instant confirm = Instant.parse("2026-12-20T08:06:24Z");
        // майнер поставил блоку время через 3 с, а терминал увидел блок через 83 с — верим терминалу
        assertThat(TransactionService.secondsUntilBlock(confirm, confirm.plusSeconds(3), confirm.plusSeconds(83))).isEqualTo(83);
        // бэкенд был выключен и увидел блок через 20 мин — берём время блока
        assertThat(TransactionService.secondsUntilBlock(confirm, confirm.plusSeconds(70), confirm.plusSeconds(1200))).isEqualTo(70);
    }

    // ------------------------------------------------------------------ таймаут бездействия (terminal.idle.timeout = 120 с)

    @Test
    void idleWithoutNotesCancels() {
        UUID id = service.create(UA).getId();

        service.closeIdle(Instant.now().plusSeconds(100));
        assertThat(service.get(id).getState()).isEqualTo(TxState.ACCEPTING);

        service.closeIdle(Instant.now().plusSeconds(125));
        assertThat(service.get(id).getState()).isEqualTo(TxState.ROLLED_BACK);
        assertThat(types(id)).endsWith("IDLE_TIMEOUT", "ROLLED_BACK");
        assertThat(payload(id, "IDLE_TIMEOUT")).contains("\"action\":\"CANCEL\"");
        verify(wallet, never()).send(anyString(), anyLong(), anyString());
    }

    @Test
    void idleWithNotesSendsZecToTheEnteredAddress() {
        UUID id = service.create(UA).getId();
        cash.insert(id, 5000);

        service.closeIdle(Instant.now().plusSeconds(125));

        TransactionEntity t = service.get(id);
        assertThat(t.getState()).isEqualTo(TxState.COMPLETED);
        assertThat(t.getAmountKzt()).isEqualTo(5000);
        verify(wallet, times(1)).send(eq(UA), anyLong(), anyString());
        assertThat(types(id)).endsWith("IDLE_TIMEOUT", "CASH_COMMITTED", "SENDING", "DONE");
        assertThat(payload(id, "IDLE_TIMEOUT")).contains("\"action\":\"SEND\"");
    }

    @Test
    void idleOverLimitReturnsNotes() {
        UUID id = service.create(UA).getId();
        for (int i = 0; i < 6; i++) {
            cash.insert(id, 10000);
        }

        service.closeIdle(Instant.now().plusSeconds(125));

        assertThat(service.get(id).getState()).isEqualTo(TxState.ROLLED_BACK);
        assertThat(payload(id, "IDLE_TIMEOUT")).contains("\"action\":\"RETURN\"");
        verify(wallet, never()).send(anyString(), anyLong(), anyString());
    }

    @Test
    void touchAndNotesPostponeClosing() {
        UUID id = service.create(UA).getId();
        assertThat(service.idleSecondsLeft(service.get(id))).isBetween(115L, 120L);

        service.touch(id);
        service.closeIdle(Instant.now().plusSeconds(100));
        assertThat(service.get(id).getState()).isEqualTo(TxState.ACCEPTING);

        cash.insert(id, 1000);
        service.closeIdle(Instant.now().plusSeconds(100));
        assertThat(service.get(id).getState()).isEqualTo(TxState.ACCEPTING);
        assertThat(types(id)).doesNotContain("IDLE_TIMEOUT");

        service.cancel(id);
        assertThat(service.idleSecondsLeft(service.get(id))).isNull();
    }

    // ------------------------------------------------------------------ баланс кошелька (курс 150 000 ₸, комиссия 3 %)

    @Test
    void lowBalanceLowersTheLimit() {
        // 0,1005 ZEC − резерв 0,0005 = 0,1 ZEC ≈ 15 000 ₸; −2 % запас на курс, +3 % комиссия → 15 000 ₸
        doReturn(10_050_000L).when(wallet).spendableBalanceZatoshi();
        UUID id = service.create(UA).getId();
        assertThat(service.get(id).getMaxAmountKzt()).isEqualTo(15000);

        cash.insert(id, 10000);
        assertThat(types(id)).doesNotContain("LIMIT_EXCEEDED");
        cash.insert(id, 10000);
        assertThat(types(id)).contains("LIMIT_EXCEEDED");
        assertThatThrownBy(() -> service.confirm(id)).isInstanceOf(ApiException.class).hasMessageContaining("15000");
    }

    @Test
    void emptyWalletRefusesToStart() {
        doReturn(0L).when(wallet).spendableBalanceZatoshi();
        assertThatThrownBy(() -> service.create(UA)).isInstanceOf(ApiException.class)
                .hasMessageContaining("не принимает").hasMessageContaining("закончились");
        assertThat(service.active()).isEmpty();
    }

    @Test
    void syncingWalletRefusesToStart() {
        doThrow(new WalletNotReadyException("catching up")).when(wallet).spendableBalanceZatoshi();
        assertThatThrownBy(() -> service.create(UA)).isInstanceOf(ApiException.class)
                .hasMessageContaining("синхронизируется");
    }

    @Test
    void balanceDropBeforeConfirmKeepsNotesInEscrow() {
        UUID id = service.create(UA).getId();
        cash.insert(id, 5000);
        doReturn(0L).when(wallet).spendableBalanceZatoshi();

        assertThatThrownBy(() -> service.confirm(id)).isInstanceOf(ApiException.class).hasMessageContaining("Вернуть купюры");
        assertThat(service.get(id).getState()).isEqualTo(TxState.ACCEPTING);   // CashInEnd не было
        assertThat(types(id)).contains("INSUFFICIENT_FUNDS");
        verify(wallet, never()).send(anyString(), anyLong(), anyString());
        assertThat(service.cancel(id).getState()).isEqualTo(TxState.ROLLED_BACK);
    }

    @Test
    void idleWithNotesReturnsThemWhenWalletCannotPay() {
        UUID id = service.create(UA).getId();
        cash.insert(id, 5000);
        doReturn(0L).when(wallet).spendableBalanceZatoshi();

        service.closeIdle(Instant.now().plusSeconds(125));

        assertThat(service.get(id).getState()).isEqualTo(TxState.ROLLED_BACK);
        assertThat(payload(id, "IDLE_TIMEOUT")).contains("\"action\":\"RETURN\"");
    }

    private String payload(UUID id, String type) {
        return service.events(id).stream().filter(e -> e.getType().equals(type)).findFirst().orElseThrow().getPayload();
    }

    private List<String> types(UUID id) {
        return service.events(id).stream().map(TransactionEventEntity::getType).toList();
    }
}
