package com.npjourney.pipeline.client;

import static org.assertj.core.api.Assertions.*;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class ExternalJsonClientTest {
    @Test void sendsEncodedKeyOnceAndDecodesUtf8() throws Exception {
        var query = new AtomicReference<String>();
        var header = new AtomicReference<String>();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/test", exchange -> {
            query.set(exchange.getRequestURI().getRawQuery());
            header.set(exchange.getRequestHeaders().getFirst("X-NCP-APIGW-API-KEY-ID"));
            byte[] data = "{\"name\":\"정읍\"}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, data.length);
            exchange.getResponseBody().write(data);
            exchange.close();
        });
        server.start();
        try {
            var result = new ExternalJsonClient(new ObjectMapper()).get("http://127.0.0.1:" + server.getAddress().getPort() + "/test",
                    Map.of("serviceKey", "a+b/c=", "query", "정읍"), Map.of("X-NCP-APIGW-API-KEY-ID", "test-id"));
            assertThat(result.path("name").asText()).isEqualTo("정읍");
            assertThat(query.get()).contains("serviceKey=a%2Bb%2Fc%3D");
            assertThat(header.get()).isEqualTo("test-id");
        } finally { server.stop(0); }
    }
}
