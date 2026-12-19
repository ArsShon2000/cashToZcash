package com.cashtozcash.terminal.cash.cim;

import static org.assertj.core.api.Assertions.assertThat;

import com.cashtozcash.terminal.cash.CashDeviceException;
import com.cashtozcash.terminal.cash.CashEventListener;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * Против запущенного C++ cim-service на этом компьютере: Java открывает приём, купюры «вставляются»
 * через порт пульта 5847, как это делает /panel. Добавляет 5 000 ₸ в виртуальную кассету.
 * Пропускается, если сервис не запущен или приём уже открыт другим клиентом (например, /admin).
 */
class CimLiveTest {

    @Test
    void javaReceivesNotesInsertedOnThePanel() throws Exception {
        Assumptions.assumeTrue(open(5846) && open(5847), "cim-service is not running on 127.0.0.1:5846/5847");

        List<String> events = new CopyOnWriteArrayList<>();
        CashEventListener listener = new CashEventListener() {
            @Override public void noteAccepted(UUID id, int kzt) { events.add("accepted " + kzt); }
            @Override public void noteRejected(UUID id, String reason) { events.add("rejected"); }
            @Override public void deviceError(UUID id, String message) { events.add("error " + message); }
        };
        UUID tx = UUID.randomUUID();
        try (CimCashAcceptor cim = new CimCashAcceptor(
                URI.create("ws://127.0.0.1:5846/xfs4iot/v1.0/cashacceptor"), new ObjectMapper(), Duration.ofSeconds(10))) {
            try {
                cim.startCashIn(tx, listener);
            } catch (CashDeviceException e) {
                Assumptions.assumeTrue(!e.getMessage().contains("cashInActive"), "another client holds the session: " + e.getMessage());
                throw e;
            }
            WebSocket panel = HttpClient.newHttpClient().newWebSocketBuilder()
                    .buildAsync(URI.create("ws://127.0.0.1:5847/sim"), new WebSocket.Listener() {}).get(5, TimeUnit.SECONDS);

            panel.sendText("{\"action\":\"insert\",\"denomination\":5000}", true).join();
            waitFor(events, 1);
            panel.sendText("{\"action\":\"fake\"}", true).join();
            waitFor(events, 2);
            panel.sendText("{\"action\":\"insert\",\"denomination\":1000}", true).join();
            waitFor(events, 3);

            int deposited = cim.endCashIn(tx);
            panel.sendClose(WebSocket.NORMAL_CLOSURE, "done").join();

            assertThat(events).containsExactly("accepted 5000", "rejected", "accepted 1000");
            assertThat(deposited).isEqualTo(6000);
        }
    }

    private static void waitFor(List<String> events, int n) throws InterruptedException {
        for (int i = 0; i < 50 && events.size() < n; i++) {
            Thread.sleep(100);
        }
        assertThat(events).as("events so far").hasSizeGreaterThanOrEqualTo(n);
    }

    private static boolean open(int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", port), 500);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
