import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.util.concurrent.*;

// Java 21 interoperability probe. Only run against an idle, local simulator.
public final class CimProbe implements WebSocket.Listener, AutoCloseable {
    private final BlockingQueue<String> frames = new LinkedBlockingQueue<>();
    private final StringBuilder buffer = new StringBuilder();
    private final WebSocket socket;

    CimProbe(String uri) {
        socket = HttpClient.newHttpClient().newWebSocketBuilder()
            .buildAsync(URI.create(uri), this).orTimeout(5, TimeUnit.SECONDS).join();
    }

    @Override public CompletionStage<?> onText(WebSocket ws, CharSequence text, boolean last) {
        buffer.append(text);
        if (last) {
            frames.add(buffer.toString());
            buffer.setLength(0);
        }
        ws.request(1);
        return null;
    }

    @Override public void close() {
        socket.sendClose(WebSocket.NORMAL_CLOSURE, "done").join();
    }

    private void send(String message) {
        System.out.println(message);
        socket.sendText(message, true).join();
    }

    private void expect(String... parts) throws InterruptedException {
        String frame = frames.poll(5, TimeUnit.SECONDS);
        if (frame == null) throw new AssertionError("No response for " + String.join(", ", parts));
        System.out.println(frame);
        for (var part : parts)
            if (!frame.contains(part)) throw new AssertionError("Expected " + part + " in " + frame);
    }

    private int id;

    private void command(String name) throws InterruptedException {
        send("""
            {"header":{"type":"command","name":"%s","version":"2.0","requestId":%d},"payload":{}}"""
            .formatted(name, ++id));
        expect("\"type\":\"acknowledge\"", name, "\"requestId\":" + id);
    }

    private void complete(String name, String expected) throws InterruptedException {
        command(name);
        expect("\"type\":\"completion\"", "\"completionCode\":null", expected);
    }

    private void read(CimProbe panel, String action) throws InterruptedException {
        command("CashAcceptor.CashIn");
        expect("CashAcceptor.InsertItemsEvent");
        panel.send(action);
    }

    private void scenario(CimProbe panel) throws Exception {
        panel.expect("\"cashInActive\":false", "\"jammed\":false");
        complete("Common.Status", "\"device\":\"online\"");
        complete("Common.Capabilities", "selfServiceBill");
        complete("CashManagement.GetBankNoteTypes", "type10000KZT1");
        complete("CashAcceptor.CashInStart", "success");
        read(panel, "{\"action\":\"insert\",\"denomination\":5000}");
        expect("type5000KZT1", "\"fit\":1");
        read(panel, "{\"action\":\"fake\"}");
        expect("CashAcceptor.InputRefuseEvent", "counterfeit");
        expect("\"items\":null");
        read(panel, "{\"action\":\"insert\",\"denomination\":3000}");
        expect("CashAcceptor.InputRefuseEvent", "invalidBill");
        expect("\"items\":null");
        complete("CashAcceptor.CashInEnd", "\"deposited\":{\"type5000KZT1\":{\"fit\":1}}");
        complete("CashAcceptor.CashInStart", "success");
        read(panel, "{\"action\":\"insert\",\"denomination\":2000}");
        expect("type2000KZT1", "\"fit\":1");
        read(panel, "{\"action\":\"jam\"}");
        expect("CashManagement.NoteErrorEvent", "otherNoteError");
        expect("\"completionCode\":\"hardwareError\"");
        command("CashAcceptor.CashInEnd");
        expect("\"completionCode\":\"hardwareError\"");
        complete("CashAcceptor.CashInRollback", "success");
        expect("CashManagement.ItemsTakenEvent", "unsolicited");
        command("CashDispenser.Dispense");
        expect("\"completionCode\":\"unsupportedCommand\"");
        complete("Common.Status", "\"device\":\"online\"");
    }

    public static void main(String[] args) throws Exception {
        try (var panel = new CimProbe("ws://127.0.0.1:5847/sim");
             var cim = new CimProbe("ws://127.0.0.1:5846/xfs4iot/v1.0/cashacceptor")) {
            cim.scenario(panel);
        }
    }
}
