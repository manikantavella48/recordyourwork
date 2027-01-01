package com.recordyourwork.auth.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class EmailServiceTest {

    @Test
    void sendsPasswordResetEmailViaBrevoHttpsEndpoint() throws Exception {
        AtomicReference<String> receivedBody = new AtomicReference<>("");
        AtomicReference<String> receivedApiKey = new AtomicReference<>("");

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v3/smtp/email", exchange -> {
            receivedApiKey.set(exchange.getRequestHeaders().getFirst("api-key"));
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] resp = "{\"messageId\":\"ok-123\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(201, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        server.start();
        try {
            String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/v3/smtp/email";
            EmailService service = new EmailService(
                    new ObjectMapper(),
                    "test-brevo-key",
                    "",
                    "sender@example.com",
                    "RecordYourWork",
                    "https://recordyourwork.onrender.com",
                    endpoint,
                    "http://127.0.0.1:1/unused"
            );

            assertTrue(service.isConfigured());
            boolean sent = service.sendPasswordResetEmail("user@example.com", "Manikanta", "tok_abc_123");
            assertTrue(sent);
            assertTrue("test-brevo-key".equals(receivedApiKey.get()));
            assertTrue(receivedBody.get().contains("tok_abc_123"));
            assertTrue(receivedBody.get().contains("https://recordyourwork.onrender.com/pages/login.html?resetToken=tok_abc_123"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void reportsUnconfiguredWhenNoProviderKeySet() {
        EmailService service = new EmailService(
                new ObjectMapper(), "", "", "", "RecordYourWork",
                "http://localhost:3000", "http://127.0.0.1:1", "http://127.0.0.1:1"
        );
        assertFalse(service.isConfigured());
        assertFalse(service.sendPasswordResetEmail("user@example.com", "Test", "tok1"));
    }
}
