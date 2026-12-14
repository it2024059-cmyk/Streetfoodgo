package gr.hua.streetfoodgo.courier;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.HttpClientErrorException;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

// Δοκιμάζει τον CourierAdapter απέναντι σε έναν ψεύτικο HTTP server,
// ώστε να ελέγχουμε επαναλαμβανόμενα timeouts, 5xx και retry.
class CourierAdapterTest {

    // Τι θα απαντήσει ο ψεύτικος server: κωδικός, σώμα και καθυστέρηση
    private record Reply(int status, String body, long delayMs) {
    }

    private static final String OK_BODY =
            "{\"deliveryId\":\"Delivery-1\",\"orderId\":\"order-1\",\"status\":\"Assigned\"}";

    private HttpServer server;
    // Πόσα αιτήματα έλαβε ο server συνολικά
    private final AtomicInteger requests = new AtomicInteger();
    // Το Idempotency-Key που έφτασε σε κάθε αίτημα
    private final List<String> idKeys = new CopyOnWriteArrayList<>();
    // Ορίζεται από κάθε test: τι απαντά ο server στο n-οστό αίτημα
    private volatile IntFunction<Reply> behaviour;

    private CourierAdapter adapter;
    private final CreateDeliveryRequest request =
            new CreateDeliveryRequest("order-1", "Ermou 1", "Patision 10");

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/", exchange -> {
            int n = requests.incrementAndGet();
            idKeys.add(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
            Reply reply = behaviour.apply(n);
            try {
                Thread.sleep(reply.delayMs());
                byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(reply.status(), bytes.length);
                exchange.getResponseBody().write(bytes);
            } catch (Exception ignored) {
                // ο client μπορεί να έχει ήδη κλείσει τη σύνδεση (timeout)
            } finally {
                exchange.close();
            }
        });
        server.start();
        int port = server.getAddress().getPort();

        // connect timeout 500 ms, read timeout 300 ms, 3 προσπάθειες, αναμονή 50 ms
        adapter = new CourierAdapter("http://localhost:" + port, "test-token", 500, 300, 3, 50);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void remote503_isRetriedThreeTimes_thenThrowsUnavailableCourier() {
        behaviour = n -> new Reply(503, "{}", 0);

        assertThrows(UnavailableCourier.class, () -> adapter.requestDelivery("key-1", request));

        assertEquals(3, requests.get());
    }

    @Test
    void slowResponse_timesOut_andRetriesWithSameIdempotencyKey() {
        // Ο server αργεί 1000 ms, περισσότερο από το read timeout των 300 ms
        behaviour = n -> new Reply(201, OK_BODY, 1000);

        assertThrows(UnavailableCourier.class, () -> adapter.requestDelivery("key-1", request));

        assertEquals(3, requests.get());
        // Κάθε προσπάθεια στέλνει το ΙΔΙΟ key, γι' αυτό το retry είναι ασφαλές
        assertEquals(List.of("key-1", "key-1", "key-1"), idKeys);
    }

    @Test
    void failsTwiceThenSucceeds_returnsResult() {
        behaviour = n -> n < 3 ? new Reply(503, "{}", 0) : new Reply(201, OK_BODY, 0);

        DeliveryInfo result = adapter.requestDelivery("key-1", request);

        assertEquals("Delivery-1", result.deliveryId());
        assertEquals(3, requests.get());
    }

    @Test
    void clientError409_isNotRetried() {
        behaviour = n -> new Reply(409, "{}", 0);

        assertThrows(HttpClientErrorException.class, () -> adapter.requestDelivery("key-1", request));

        assertEquals(1, requests.get());
    }
}
