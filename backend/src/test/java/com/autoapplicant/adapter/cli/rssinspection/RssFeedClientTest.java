package com.autoapplicant.adapter.cli.rssinspection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The inspector follows links out of the feed it is pointed at, so it gets the crawler's guard. */
class RssFeedClientTest {

    private static final int OK = 200;
    private static final String FEED =
            "<rss><channel><item><title>Job</title><link>https://example.com/1</link></item>"
                    + "</channel></rss>";

    private final RssFeedClient client = new RssFeedClient();
    private final List<String> hits = new ArrayList<>();
    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", this::serveFeed);
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    void aFeedOnAPrivateAddressIsRefusedWithoutBeingRequested() {
        assertThatThrownBy(() -> client.items(loopback("/feed"))).isInstanceOf(IOException.class);
        assertThat(hits).isEmpty();
    }

    @Test
    void aPageOnAPrivateAddressIsRefusedWithoutBeingRequested() {
        assertThatThrownBy(() -> client.pageBody(loopback("/page"))).isInstanceOf(IOException.class);
        assertThat(hits).isEmpty();
    }

    private String loopback(String path) {
        return "http://127.0.0.1:" + server.getAddress().getPort() + path;
    }

    private void serveFeed(HttpExchange exchange) throws IOException {
        hits.add(exchange.getRequestURI().toString());
        byte[] body = FEED.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/rss+xml");
        exchange.sendResponseHeaders(OK, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
