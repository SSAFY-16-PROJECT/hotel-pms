package com.ssafy.hotelpms.channel.outbound;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

final class FakeOta {

    private final HttpServer server;
    private final List<Received> received = new CopyOnWriteArrayList<>();
    private volatile int status = 200;
    private volatile boolean down;
    private volatile boolean silent;

    FakeOta() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.createContext("/api/channel/ari-updates", exchange -> {
            byte[] body = exchange.getRequestBody().readAllBytes();
            if (down) {
                exchange.close();
                return;
            }
            received.add(new Received(
                    exchange.getRequestHeaders().getFirst("X-Sent-At"),
                    exchange.getRequestHeaders().getFirst("X-Signature"),
                    new String(body, StandardCharsets.UTF_8)));
            if (silent) {
                return;
            }
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
    }

    String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    void reset() {
        received.clear();
        status = 200;
        down = false;
        silent = false;
    }

    void reply(int status) {
        this.status = status;
    }

    void goDown() {
        down = true;
    }

    void goSilent() {
        silent = true;
    }

    List<Received> received() {
        return received;
    }

    record Received(String sentAt, String signature, String body) {
    }
}
