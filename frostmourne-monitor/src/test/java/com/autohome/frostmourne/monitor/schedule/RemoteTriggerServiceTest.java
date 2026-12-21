package com.autohome.frostmourne.monitor.schedule;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

public class RemoteTriggerServiceTest {

    private HttpServer server;
    private final AtomicReference<String> userAgent = new AtomicReference<>();
    private final AtomicReference<String> query = new AtomicReference<>();
    private final AtomicInteger status = new AtomicInteger(-1);

    @BeforeEach
    public void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/alarm/run", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                String ua = exchange.getRequestHeaders().getFirst("User-Agent");
                userAgent.set(ua);
                query.set(exchange.getRequestURI().getQuery());

                // Reproduce the Cloudflare Browser Integrity Check that rejects the JDK's
                // default "Java/..." User-Agent with HTTP 403 "error code: 1010" (issue #170).
                boolean blocked = ua == null || ua.startsWith("Java/");
                int code = blocked ? 403 : 200;
                status.set(code);
                byte[] body = (blocked ? "error code: 1010" : "{\"returncode\":0,\"message\":\"ok\"}")
                    .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", blocked ? "text/plain" : "application/json");
                exchange.sendResponseHeaders(code, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            }
        });
        server.start();
    }

    @AfterEach
    public void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    public void triggerSendsBrowserCompatibleUserAgent() throws Exception {
        RemoteTriggerService service = new RemoteTriggerService();
        setField(service, "restTemplate", new RestTemplate());
        setField(service, "frostmourneMonitorAddress", "http://127.0.0.1:" + server.getAddress().getPort());

        service.trigger(7L);

        assertEquals(200, status.get(), "scheduled trigger must not be blocked as a non-browser client");
        assertNotNull(userAgent.get());
        assertFalse(userAgent.get().startsWith("Java/"), "default JDK User-Agent is blocked by Cloudflare");
        assertEquals("_appId=frostmourne-monitor&alarmId=7", query.get());
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
