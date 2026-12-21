package com.ssafy.mockota.console;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.Executors;

final class FakePms {

    private final HttpServer server;
    private final List<Received> received = Collections.synchronizedList(new ArrayList<>());
    private final Deque<Reply> replies = new ConcurrentLinkedDeque<>();

    FakePms() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.setExecutor(Executors.newFixedThreadPool(16));
        server.createContext("/api/ota/reservation-notifs", exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            received.add(new Received(
                    exchange.getRequestHeaders().getFirst("X-Sent-At"),
                    exchange.getRequestHeaders().getFirst("X-Signature"),
                    new String(body, StandardCharsets.UTF_8)));
            Reply reply = replies.pollFirst();
            if (reply == null) {
                reply = processed();
            }
            byte[] out = reply.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(reply.status(), out.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(out);
            }
        });
        server.start();
    }

    String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    void reset() {
        received.clear();
        replies.clear();
    }

    void reply(int status, String body) {
        replies.addLast(new Reply(status, body));
    }

    List<Received> received() {
        synchronized (received) {
            return List.copyOf(received);
        }
    }

    static Reply processed() {
        return new Reply(200, """
                {"code":"SUCCESS","message":"success","data":{"result":"PROCESSED","reservationNo":"R270801-0001"}}
                """);
    }

    record Reply(int status, String body) {
    }

    record Received(String sentAt, String signature, String body) {
    }
}
