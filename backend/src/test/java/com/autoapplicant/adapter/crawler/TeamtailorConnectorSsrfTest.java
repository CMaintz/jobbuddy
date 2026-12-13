package com.autoapplicant.adapter.crawler;

import static org.assertj.core.api.Assertions.assertThat;

import com.autoapplicant.config.AppProperties;
import com.autoapplicant.domain.job.JobSource;
import com.autoapplicant.domain.job.RawJobData;
import com.autoapplicant.port.out.crawler.CrawlConfig;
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

/**
 * A career-page URL is configuration, but it names a host the crawler then talks to; one that
 * points at loopback (or anything the SSRF guard refuses) must not be requested at all.
 */
class TeamtailorConnectorSsrfTest {

    private static final int OK = 200;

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
    void aCareerPageOnAPrivateAddressIsNeverRequested() {
        AppProperties props = new AppProperties();
        props.getTeamtailor().setCareerPageUrls(
                List.of("http://127.0.0.1:" + server.getAddress().getPort()));
        List<RawJobData> found = new ArrayList<>();

        new TeamtailorConnector(props).fetchJobs(new CrawlConfig(
                JobSource.TEAMTAILOR, 1, 0L, List.of(), guid -> false, found::add, guid -> { }, false));

        assertThat(hits).isEmpty();
        assertThat(found).isEmpty();
    }

    private void serveFeed(HttpExchange exchange) throws IOException {
        hits.add(exchange.getRequestURI().toString());
        byte[] body = CrawlerFixtures.read("teamtailor/jobs.rss").getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/rss+xml");
        exchange.sendResponseHeaders(OK, body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }
}
