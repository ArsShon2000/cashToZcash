package com.cashtozcash.terminal.cash.cim;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.cashtozcash.terminal.cash.CashDeviceException;
import com.cashtozcash.terminal.cash.CashEventListener;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Клиент против кадров из contract/cim/examples (их записал C++ сервис Арса). Сервера нет:
 * ответы подаются в onFrame, requestId подменяется на тот, что выбрал клиент.
 */
class CimCashAcceptorContractTest {

    static final Path EXAMPLES = Path.of("..", "contract", "cim", "examples");

    final ObjectMapper mapper = new ObjectMapper();
    final BlockingQueue<JsonNode> sent = new LinkedBlockingQueue<>();
    final List<String> events = new ArrayList<>();
    final UUID tx = UUID.randomUUID();
    CimCashAcceptor cim;

    final CashEventListener listener = new CashEventListener() {
        @Override public void noteAccepted(UUID id, int kzt) { events.add("accepted " + kzt); }
        @Override public void noteRejected(UUID id, String reason) { events.add("rejected " + reason); }
        @Override public void deviceError(UUID id, String message) { events.add("error " + message); }
    };

    @BeforeEach
    void setUp() {
        cim = new CimCashAcceptor(mapper, Duration.ofSeconds(5), text -> {
            try {
                sent.add(mapper.readTree(text));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    @Test
    void acceptRefuseAndEndAsInTheContract() throws Exception {
        CompletableFuture<Void> start = CompletableFuture.runAsync(() -> cim.startCashIn(tx, listener));
        reply(expect("CashManagement.GetBankNoteTypes"), "banknotetypes.json");
        reply(expect("CashAcceptor.CashInStart"), "cashinstart.json");
        start.get(5, TimeUnit.SECONDS);

        reply(expect("CashAcceptor.CashIn"), "cashin-note-accepted.json");   // 5 000 ₸
        reply(expect("CashAcceptor.CashIn"), "cashin-fake.json");            // подделка
        reply(expect("CashAcceptor.CashIn"), "cashin-invalid.json");         // 3 000 ₸ — нет такого номинала
        int pendingRead = expect("CashAcceptor.CashIn");                      // ждёт следующую купюру

        CompletableFuture<Integer> end = CompletableFuture.supplyAsync(() -> cim.endCashIn(tx));
        int endId = expect("CashAcceptor.CashInEnd");
        cim.onFrame(canceled(pendingRead));                                   // сервис сначала отменяет CashIn
        reply(endId, "cashinend.json");

        assertThat(end.get(5, TimeUnit.SECONDS)).isEqualTo(5000);
        assertThat(events).containsExactly(
                "accepted 5000",
                "rejected купюра не прошла проверку подлинности",
                "rejected купюра не распознана или номинал не принимается");
        assertThat(sent).isEmpty();                                           // после End новых CashIn нет
    }

    @Test
    void jamBlocksEndThenRollbackReturnsNotes() throws Exception {
        CompletableFuture<Void> start = CompletableFuture.runAsync(() -> cim.startCashIn(tx, listener));
        reply(expect("CashManagement.GetBankNoteTypes"), "banknotetypes.json");
        reply(expect("CashAcceptor.CashInStart"), "restart.json");
        start.get(5, TimeUnit.SECONDS);

        reply(expect("CashAcceptor.CashIn"), "second-note.json");            // 2 000 ₸
        reply(expect("CashAcceptor.CashIn"), "cashin-jam.json");             // замятие

        assertThat(events).containsExactly(
                "accepted 2000",
                "error ошибка при приёме купюры: otherNoteError",
                "error купюроприёмник: hardwareError");
        assertThat(sent).isEmpty();                                           // после hardwareError цикл остановлен

        CompletableFuture<Integer> end = CompletableFuture.supplyAsync(() -> cim.endCashIn(tx));
        reply(expect("CashAcceptor.CashInEnd"), "blocked-end.json");
        assertThatThrownBy(() -> end.join()).hasCauseInstanceOf(CashDeviceException.class)
                .hasMessageContaining("hardwareError");

        CompletableFuture<Void> rollback = CompletableFuture.runAsync(() -> cim.rollback(tx));
        reply(expect("CashAcceptor.CashInRollback"), "cashinrollback.json");
        rollback.get(5, TimeUnit.SECONDS);
    }

    @Test
    void unsupportedCommandIsReportedAsDeviceError() throws Exception {
        CompletableFuture<Void> start = CompletableFuture.runAsync(() -> cim.startCashIn(tx, listener));
        reply(expect("CashManagement.GetBankNoteTypes"), "unsupported.json");
        assertThatThrownBy(() -> start.get(5, TimeUnit.SECONDS)).hasCauseInstanceOf(CashDeviceException.class)
                .hasMessageContaining("unsupportedCommand");
    }

    // ------------------------------------------------------------------ helpers

    /** Дождаться команды, которую отправил клиент, и вернуть её requestId. */
    int expect(String name) throws InterruptedException {
        JsonNode cmd = sent.poll(5, TimeUnit.SECONDS);
        assertThat(cmd).as("client should send " + name).isNotNull();
        assertThat(cmd.path("header").path("type").asText()).isEqualTo("command");
        assertThat(cmd.path("header").path("name").asText()).isEqualTo(name);
        return cmd.path("header").path("requestId").asInt();
    }

    /** Подать ответные кадры сервиса из файла примера, подменив requestId. Кадры пульта (action) и команды пропускаются. */
    void reply(int requestId, String file) throws Exception {
        for (JsonNode frame : mapper.readTree(Files.readString(EXAMPLES.resolve(file)))) {
            if (frame.has("action") || "command".equals(frame.path("header").path("type").asText())) {
                continue;
            }
            ObjectNode copy = frame.deepCopy();
            ObjectNode h = (ObjectNode) copy.get("header");
            if (h.has("requestId")) {
                h.put("requestId", requestId);
            }
            cim.onFrame(copy.toString());
        }
    }

    String canceled(int requestId) {
        return "{\"header\":{\"completionCode\":\"canceled\",\"name\":\"CashAcceptor.CashIn\",\"requestId\":" + requestId
                + ",\"type\":\"completion\",\"version\":\"2.0\"},\"payload\":{\"completionCode\":\"canceled\"}}";
    }
}
