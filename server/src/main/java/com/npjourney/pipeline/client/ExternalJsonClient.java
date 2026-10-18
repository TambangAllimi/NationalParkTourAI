package com.npjourney.pipeline.client;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** Server-side API transport. Credentials and response bodies must not be logged. */
@Component
public class ExternalJsonClient {
    private final ObjectMapper mapper;
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2)).followRedirects(HttpClient.Redirect.NEVER).build();

    public ExternalJsonClient(ObjectMapper mapper) { this.mapper = mapper; }

    public JsonNode get(String endpoint, Map<String, String> query, Map<String, String> headers)
            throws IOException, InterruptedException {
        StringBuilder url = new StringBuilder(endpoint).append('?');
        for (var entry : query.entrySet()) {
            if (url.charAt(url.length() - 1) != '?') url.append('&');
            url.append(encode(entry.getKey())).append('=').append(encode(entry.getValue()));
        }
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url.toString()))
                .timeout(Duration.ofSeconds(5)).GET().header("Accept", "application/json");
        headers.forEach(request::header);
        HttpResponse<String> response = client.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) throw new IOException("Upstream HTTP status " + response.statusCode());
        return mapper.readTree(response.body());
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
