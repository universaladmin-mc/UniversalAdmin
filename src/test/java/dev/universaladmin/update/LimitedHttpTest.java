package dev.universaladmin.update;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the JDK's own timeout does not cover: everything after the headers. */
class LimitedHttpTest {

    private static final int MEGABYTE = 1024 * 1024;

    private final LimitedHttp http = new LimitedHttp();
    /** Goes to zero when the other side sees that nobody listens any more. */
    private final CountDownLatch gone = new CountDownLatch(1);
    private HttpServer server;

    @BeforeEach
    void serve() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/whole", exchange -> {
            exchange.sendResponseHeaders(200, MEGABYTE);
            exchange.getResponseBody().write(new byte[MEGABYTE]);
            exchange.close();
        });
        // A byte now and then, for ever.
        server.createContext("/stalled", exchange -> {
            exchange.sendResponseHeaders(200, MEGABYTE);
            try {
                while (true) {
                    exchange.getResponseBody().write(1);
                    exchange.getResponseBody().flush();
                    Thread.sleep(50);
                }
            } catch (IOException | InterruptedException e) {
                gone.countDown();
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        http.close();
        server.stop(0);
    }

    @Test
    void aCompleteAnswerArrives() throws Exception {
        assertArrayEquals(new byte[MEGABYTE], http.get(request("/whole"), Duration.ofSeconds(10), 1).body());
    }

    @Test
    void anAnswerThatNeverEndsIsGivenUpAndTheConnectionClosed() {
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            assertThrows(HttpTimeoutException.class, () -> http.get(request("/stalled"), Duration.ofMillis(500), 1));
            assertTrue(gone.await(10, TimeUnit.SECONDS));
        });
    }

    @Test
    void whatIsTooLargeIsGivenUp() {
        server.createContext("/large", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            try {
                while (true) {
                    exchange.getResponseBody().write(new byte[MEGABYTE]);
                }
            } catch (IOException e) {
                gone.countDown();
            }
        });

        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            UpdateException tooLarge = assertThrows(UpdateException.class, () -> http.get(request("/large"), Duration.ofSeconds(15), 2));
            assertEquals(UpdateProblem.of(UpdateProblem.Reason.TOO_LARGE, "2"), tooLarge.problem());
            assertTrue(gone.await(10, TimeUnit.SECONDS));
        });
    }

    /** The reason staff read depends on the type of the exception. */
    @Test
    void aConnectionThatFailsIsStillAnIOExceptionOfItsOwn() {
        server.stop(0);

        assertThrows(ConnectException.class, () -> http.get(request("/whole"), Duration.ofSeconds(10), 1));
    }

    private HttpRequest request(String path) {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path)).build();
    }
}
