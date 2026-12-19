package com.cashtozcash.terminal.cash.cim;

import com.cashtozcash.terminal.cash.CashAcceptor;
import com.cashtozcash.terminal.cash.CashDeviceException;
import com.cashtozcash.terminal.cash.CashEventListener;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Клиент XFS4IoT CashAcceptor поверх WebSocket к C++ cim-service (контракт: contract/cim).
 *
 * <p>Порядок: GetBankNoteTypes (справочник номиналов) → CashInStart → цикл CashIn (одна команда ждёт
 * одну купюру; после completion отправляем следующую) → CashInEnd или CashInRollback. Если End/Rollback
 * приходит во время ожидающего CashIn, сервис сначала завершает тот CashIn с кодом canceled.
 *
 * <p>Все входящие кадры обрабатываются в одном потоке {@code cim-io}, там же вызывается listener.
 */
public class CimCashAcceptor implements CashAcceptor, AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(CimCashAcceptor.class);
    private static final String VERSION = "2.0";

    private final URI uri;
    private final ObjectMapper mapper;
    private final Duration timeout;
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "cim-io");
        t.setDaemon(true);
        return t;
    });
    private java.util.concurrent.Executor dispatch = io;
    /** Вызовы listener — в своём потоке, чтобы cim-io никогда не ждал бизнес-логику (иначе End мог бы зависнуть). */
    private final ExecutorService callbackThread = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "cim-callbacks");
        t.setDaemon(true);
        return t;
    });
    private java.util.concurrent.Executor callbacks = callbackThread;
    private final AtomicInteger ids = new AtomicInteger();
    private final Map<Integer, CompletableFuture<JsonNode>> pending = new ConcurrentHashMap<>();
    private final Map<String, Integer> noteValues = new ConcurrentHashMap<>();

    private volatile Consumer<String> transport;
    private volatile WebSocket ws;

    // Текущая сессия приёма (одна на терминал).
    private volatile UUID txId;
    private volatile CashEventListener listener;
    private volatile boolean closing;
    private volatile Integer readRequestId;

    public CimCashAcceptor(URI uri, ObjectMapper mapper, Duration timeout) {
        this.uri = uri;
        this.mapper = mapper;
        this.timeout = timeout;
    }

    /** Для тестов: вместо WebSocket — функция, которая «отправляет» кадр; входящие кадры подаются в {@link #onFrame}. */
    CimCashAcceptor(ObjectMapper mapper, Duration timeout, Consumer<String> transport) {
        this(URI.create("ws://test"), mapper, timeout);
        this.transport = transport;
        this.dispatch = Runnable::run;
        this.callbacks = Runnable::run;
    }

    // ------------------------------------------------------------------ CashAcceptor

    @Override
    public void startCashIn(UUID tx, CashEventListener l) {
        ensureConnected();
        if (this.txId != null) {
            throw new CashDeviceException("Приём купюр уже открыт для операции " + this.txId);
        }
        JsonNode completion = await(command("CashAcceptor.CashInStart"));
        requireSuccess(completion, "CashInStart");
        this.txId = tx;
        this.listener = l;
        this.closing = false;
        dispatch.execute(this::requestNextNote);
    }

    @Override
    public int endCashIn(UUID tx) {
        requireSession(tx);
        closing = true;
        JsonNode completion = await(command("CashAcceptor.CashInEnd"));
        requireSuccess(completion, "CashInEnd");
        int deposited = 0;
        JsonNode storage = completion.path("payload").path("storage");
        for (var unit = storage.fields(); unit.hasNext(); ) {
            deposited += sumItems(unit.next().getValue().path("deposited"));
        }
        clearSession();
        return deposited;
    }

    @Override
    public void rollback(UUID tx) {
        requireSession(tx);
        closing = true;
        JsonNode completion = await(command("CashAcceptor.CashInRollback"));
        requireSuccess(completion, "CashInRollback");
        clearSession();
    }

    // ------------------------------------------------------------------ incoming frames

    /** Обработать один входящий кадр (JSON-текст). Вызывается в потоке cim-io (или из теста). */
    void onFrame(String text) {
        JsonNode frame;
        try {
            frame = mapper.readTree(text);
        } catch (Exception e) {
            log.warn("CIM: unreadable frame: {}", text);
            return;
        }
        JsonNode h = frame.path("header");
        String type = h.path("type").asText();
        String name = h.path("name").asText();
        int requestId = h.path("requestId").asInt(0);
        switch (type) {
            case "acknowledge" -> {
                String status = h.path("status").asText("");
                if (!status.isEmpty()) {
                    CompletableFuture<JsonNode> f = pending.remove(requestId);
                    if (f != null) {
                        f.completeExceptionally(new CashDeviceException(name + " отклонена сервисом: " + status));
                    }
                }
            }
            case "event" -> onEvent(name, frame.path("payload"));
            case "completion" -> {
                CompletableFuture<JsonNode> f = pending.remove(requestId);
                if (f != null) {
                    f.complete(frame);
                }
            }
            case "unsolicited" -> log.info("CIM unsolicited {} {}", name, frame.path("payload"));
            default -> log.debug("CIM: ignored frame {}", text);
        }
    }

    private void onEvent(String name, JsonNode payload) {
        UUID tx = txId;
        CashEventListener l = listener;
        if (tx == null || l == null) {
            return;
        }
        switch (name) {
            case "CashAcceptor.InputRefuseEvent" -> {
                String reason = refuseReason(payload.path("reason").asText());
                callbacks.execute(() -> l.noteRejected(tx, reason));
            }
            case "CashManagement.NoteErrorEvent" -> {
                String reason = payload.path("reason").asText();
                callbacks.execute(() -> l.deviceError(tx, "ошибка при приёме купюры: " + reason));
            }
            case "CashAcceptor.InsertItemsEvent" -> log.debug("CIM: waiting for a note");
            default -> log.debug("CIM event {} {}", name, payload);
        }
    }

    // ------------------------------------------------------------------ CashIn loop

    /** Отправить CashIn и ждать одну купюру. Только в потоке cim-io (или синхронно в тесте). */
    private void requestNextNote() {
        if (txId == null || closing) {
            return;
        }
        int id = ids.incrementAndGet();
        readRequestId = id;
        CompletableFuture<JsonNode> f = new CompletableFuture<>();
        pending.put(id, f);
        f.whenComplete((completion, error) -> onCashInDone(id, completion, error));
        send(id, "CashAcceptor.CashIn");
    }

    private void onCashInDone(int id, JsonNode completion, Throwable error) {
        if (readRequestId == null || readRequestId != id) {
            return;
        }
        readRequestId = null;
        UUID tx = txId;
        CashEventListener l = listener;
        if (tx == null || l == null) {
            return;
        }
        if (error != null) {
            String msg = error.getMessage();
            callbacks.execute(() -> l.deviceError(tx, "купюроприёмник: " + msg));
            return;
        }
        String code = completionCode(completion);
        switch (code) {
            case "success" -> {
                JsonNode items = completion.path("payload").path("items");
                for (var it = items.fields(); it.hasNext(); ) {
                    var e = it.next();
                    Integer value = noteValues.get(e.getKey());
                    int fit = e.getValue().path("fit").asInt(0);
                    String key = e.getKey();
                    if (value == null) {
                        callbacks.execute(() -> l.deviceError(tx, "неизвестный тип купюры " + key));
                        continue;
                    }
                    for (int i = 0; i < fit; i++) {
                        callbacks.execute(() -> l.noteAccepted(tx, value));
                    }
                }
                requestNextNote();
            }
            case "canceled" -> log.debug("CIM: CashIn {} canceled (end or rollback)", id);
            case "timeOut" -> requestNextNote();
            default -> {
                String what = describe(completion);
                callbacks.execute(() -> l.deviceError(tx, "купюроприёмник: " + what));
            }
        }
    }

    // ------------------------------------------------------------------ commands

    private CompletableFuture<JsonNode> command(String name) {
        int id = ids.incrementAndGet();
        CompletableFuture<JsonNode> f = new CompletableFuture<>();
        pending.put(id, f);
        send(id, name);
        return f;
    }

    private void send(int requestId, String name) {
        ObjectNode msg = mapper.createObjectNode();
        ObjectNode h = msg.putObject("header");
        h.put("type", "command");
        h.put("name", name);
        h.put("version", VERSION);
        h.put("requestId", requestId);
        msg.putObject("payload");
        Consumer<String> t = transport;
        if (t == null) {
            CompletableFuture<JsonNode> f = pending.remove(requestId);
            if (f != null) {
                f.completeExceptionally(new CashDeviceException("нет связи с купюроприёмником"));
            }
            return;
        }
        try {
            t.accept(msg.toString());
        } catch (RuntimeException e) {
            CompletableFuture<JsonNode> f = pending.remove(requestId);
            if (f != null) {
                f.completeExceptionally(new CashDeviceException("не удалось отправить " + name, e));
            }
        }
    }

    private JsonNode await(CompletableFuture<JsonNode> f) {
        try {
            return f.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new CashDeviceException("купюроприёмник не ответил за " + timeout.toSeconds() + " с");
        } catch (ExecutionException e) {
            Throwable c = e.getCause();
            throw c instanceof CashDeviceException d ? d : new CashDeviceException(String.valueOf(c), c);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new CashDeviceException("прервано");
        }
    }

    // ------------------------------------------------------------------ connection

    private synchronized void ensureConnected() {
        if (transport != null && noteValues.isEmpty()) {
            loadNoteTypes();
        }
        if (transport != null) {
            return;
        }
        try {
            ws = HttpClient.newHttpClient().newWebSocketBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .buildAsync(uri, new Listener())
                    .get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new CashDeviceException("купюроприёмник недоступен: " + uri, e);
        }
        WebSocket socket = ws;
        transport = text -> socket.sendText(text, true).join();
        log.info("CIM connected to {}", uri);
        loadNoteTypes();
    }

    private void loadNoteTypes() {
        JsonNode completion = await(command("CashManagement.GetBankNoteTypes"));
        requireSuccess(completion, "GetBankNoteTypes");
        noteValues.clear();
        for (var it = completion.path("payload").path("items").fields(); it.hasNext(); ) {
            var e = it.next();
            if (e.getValue().path("enabled").asBoolean(true)) {
                noteValues.put(e.getKey(), e.getValue().path("cashItem").path("value").asInt());
            }
        }
        log.info("CIM note types: {}", noteValues);
    }

    private void onDisconnected(String why) {
        transport = null;
        ws = null;
        noteValues.clear();
        pending.forEach((id, f) -> f.completeExceptionally(new CashDeviceException("связь с купюроприёмником потеряна")));
        pending.clear();
        UUID tx = txId;
        CashEventListener l = listener;
        clearSession();
        if (tx != null && l != null) {
            callbacks.execute(() -> l.deviceError(tx, "связь с купюроприёмником потеряна: " + why));
        }
    }

    private final class Listener implements WebSocket.Listener {
        private final StringBuilder buf = new StringBuilder();

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            buf.append(data);
            if (last) {
                String text = buf.toString();
                buf.setLength(0);
                io.execute(() -> onFrame(text));
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            io.execute(() -> onDisconnected("closed " + statusCode + " " + reason));
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            io.execute(() -> onDisconnected(String.valueOf(error.getMessage())));
        }
    }

    @Override
    public void close() {
        WebSocket s = ws;
        if (s != null) {
            s.sendClose(WebSocket.NORMAL_CLOSURE, "shutdown");
        }
        io.shutdownNow();
        callbackThread.shutdownNow();
    }

    // ------------------------------------------------------------------ helpers

    private int sumItems(JsonNode items) {
        int sum = 0;
        for (var it = items.fields(); it.hasNext(); ) {
            var e = it.next();
            sum += noteValues.getOrDefault(e.getKey(), 0) * e.getValue().path("fit").asInt(0);
        }
        return sum;
    }

    private void requireSession(UUID tx) {
        if (txId == null || !txId.equals(tx)) {
            throw new CashDeviceException("Приём купюр для операции " + tx + " не открыт");
        }
    }

    private void clearSession() {
        txId = null;
        listener = null;
        closing = false;
        readRequestId = null;
    }

    private static String completionCode(JsonNode completion) {
        String c = completion.path("payload").path("completionCode").asText("");
        if (c.isEmpty()) {
            JsonNode h = completion.path("header").path("completionCode");
            c = h.isNull() || h.isMissingNode() ? "success" : h.asText();
        }
        return c;
    }

    private static void requireSuccess(JsonNode completion, String what) {
        if (!"success".equals(completionCode(completion))) {
            throw new CashDeviceException(what + ": " + describe(completion));
        }
    }

    private static String describe(JsonNode completion) {
        String code = completionCode(completion);
        String err = completion.path("payload").path("errorCode").asText("");
        return err.isEmpty() ? code : code + " (" + err + ")";
    }

    private static String refuseReason(String reason) {
        return switch (reason) {
            case "counterfeit" -> "купюра не прошла проверку подлинности";
            case "invalidBill" -> "купюра не распознана или номинал не принимается";
            default -> "купюра отклонена: " + reason;
        };
    }
}
