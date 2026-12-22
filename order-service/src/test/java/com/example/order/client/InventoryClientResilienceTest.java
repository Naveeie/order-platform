package com.example.order.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.order.exception.InventoryUnavailableException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.flyway.FlywayAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Runs InventoryClient inside a Spring context, so the timeout, retry, and circuit-breaker annotations
 * take effect. A small fake inventory server on localhost plays each scripted response in order.
 * The context is rebuilt after each test so the circuit-breaker state does not carry over.
 */
@SpringBootTest(classes = InventoryClientResilienceTest.TestApp.class, properties = {
        "resilience4j.retry.instances.inventory.wait-duration=50ms",
        "resilience4j.circuitbreaker.instances.inventory.wait-duration-in-open-state=500ms"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class InventoryClientResilienceTest {

    private static final String STOCK_JSON = "{\"sku\":\"ABC\",\"quantity\":5,\"priceCents\":1000}";

    record Response(int status, long delayMillis, String body) {}

    private static final AtomicInteger hits = new AtomicInteger();
    private static final Queue<Response> scripted = new ConcurrentLinkedQueue<>();
    private static volatile Response fallback = new Response(200, 0, STOCK_JSON);
    private static final HttpServer server = startFakeInventory();

    @Autowired
    private InventoryClient inventory;

    @Configuration
    @EnableAutoConfiguration(exclude = {DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class,
            FlywayAutoConfiguration.class, JpaRepositoriesAutoConfiguration.class})
    @Import(InventoryClient.class)
    static class TestApp {
    }

    @DynamicPropertySource
    static void inventoryUrl(DynamicPropertyRegistry registry) {
        registry.add("app.inventory.base-url", () -> "http://localhost:" + server.getAddress().getPort());
    }

    @BeforeEach
    void resetFakeInventory() {
        scripted.clear();
        hits.set(0);
        fallback = new Response(200, 0, STOCK_JSON);
    }

    @Test
    void retriesAServerErrorAndSucceedsOnTheNextAttempt() {
        scripted.add(new Response(500, 0, ""));

        Optional<InventoryClient.Stock> stock = inventory.find("ABC", "token");

        assertThat(stock).isPresent();
        assertThat(hits.get()).isEqualTo(2);
    }

    @Test
    void retriesATimeoutAndSucceedsOnTheNextAttempt() {
        // Longer than the 3-second read timeout, so the first attempt times out.
        scripted.add(new Response(200, 5_000, STOCK_JSON));

        Optional<InventoryClient.Stock> stock = inventory.find("ABC", "token");

        assertThat(stock).isPresent();
        assertThat(hits.get()).isEqualTo(2);
    }

    @Test
    void waitsForASlowResponseThatArrivesBeforeTheTimeoutWithoutRetrying() {
        // Slower than usual, but under the 3-second read timeout. The call succeeds, so nothing retries it.
        scripted.add(new Response(200, 2_000, STOCK_JSON));

        long startedAt = System.nanoTime();
        Optional<InventoryClient.Stock> stock = inventory.find("ABC", "token");
        long elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000;

        assertThat(stock).isPresent();
        assertThat(elapsedMillis).isGreaterThanOrEqualTo(2_000);
        assertThat(hits.get()).isEqualTo(1);
    }

    @Test
    void givesUpAfterTheAttemptLimitWhenInventoryStaysDown() {
        fallback = new Response(500, 0, "");

        assertThatThrownBy(() -> inventory.find("ABC", "token"))
                .isInstanceOf(InventoryUnavailableException.class);
        assertThat(hits.get()).isEqualTo(3);
    }

    @Test
    void doesNotRetryAClientErrorFromInventory() {
        scripted.add(new Response(400, 0, ""));

        assertThatThrownBy(() -> inventory.find("ABC", "token"))
                .isNotInstanceOf(InventoryUnavailableException.class);
        assertThat(hits.get()).isEqualTo(1);
    }

    @Test
    void opensTheCircuitAndStopsCallingInventory() {
        fallback = new Response(500, 0, "");
        attemptQuietly();
        attemptQuietly();
        int hitsWhenOpened = hits.get();

        assertThatThrownBy(() -> inventory.find("ABC", "token"))
                .isInstanceOf(InventoryUnavailableException.class);

        assertThat(hits.get()).isEqualTo(hitsWhenOpened);
    }

    @Test
    void closesTheCircuitAgainOnceInventoryRecovers() throws InterruptedException {
        fallback = new Response(500, 0, "");
        attemptQuietly();
        attemptQuietly();

        fallback = new Response(200, 0, STOCK_JSON);
        Thread.sleep(600); // longer than the 500 ms open-state wait

        assertThat(inventory.find("ABC", "token")).isPresent();
    }

    private void attemptQuietly() {
        try {
            inventory.find("ABC", "token");
        } catch (InventoryUnavailableException expected) {
            // Expected while inventory is failing.
        }
    }

    private static HttpServer startFakeInventory() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.setExecutor(Executors.newCachedThreadPool());
            server.createContext("/", exchange -> {
                hits.incrementAndGet();
                Response response = Optional.ofNullable(scripted.poll()).orElse(fallback);
                sleep(response.delayMillis());
                byte[] body = response.body().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(response.status(), body.length == 0 ? -1 : body.length);
                if (body.length > 0) {
                    exchange.getResponseBody().write(body);
                }
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void sleep(long millis) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
