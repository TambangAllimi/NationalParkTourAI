package com.npjourney.place.client;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.client.ExternalJsonClient;
import com.npjourney.pipeline.client.PlaceEnrichmentClient;
import com.npjourney.place.dto.NaverSearchResponseDto;
import com.npjourney.place.dto.NaverSearchResponseDto.Item;
import com.npjourney.place.dto.NaverSearchResponseDto.Status;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;
import tools.jackson.databind.JsonNode;

@Slf4j
@Component
public class NaverLocalSearchClient {
    private final ExternalJsonClient http;
    private final String clientId;
    private final String secret;
    private final boolean enabled;

    public NaverLocalSearchClient(ExternalJsonClient http,
            @Value("${app.naver.client-id:}") String clientId,
            @Value("${app.naver.client-secret:}") String secret,
            @Value("${app.naver.enabled:false}") boolean enabled) {
        this.http = http; this.clientId = clientId; this.secret = secret; this.enabled = enabled;
    }

    public NaverSearchResponseDto search(String input, int display, String sort) {
        String query = input == null ? "" : input.strip();
        if (query.isEmpty() || query.length() > 100 || query.codePoints().anyMatch(Character::isISOControl)
                || display < 1 || display > 5 || !("random".equals(sort) || "comment".equals(sort))) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        if (!enabled || clientId.isBlank() || secret.isBlank()) return absent(Status.NOT_CONFIGURED, query);
        try {
            JsonNode root = http.get("https://naverapihub.apigw.ntruss.com/search/v1/local",
                    Map.of("query", query, "display", Integer.toString(display), "start", "1",
                            "sort", sort, "format", "json"),
                    Map.of("X-NCP-APIGW-API-KEY-ID", clientId, "X-NCP-APIGW-API-KEY", secret));
            if (root.has("error") || root.has("errorCode") || !root.path("items").isArray()) {
                return absent(Status.UNAVAILABLE, query);
            }
            List<Item> items = new ArrayList<>();
            for (JsonNode item : root.path("items")) {
                String name = text(item, "title");
                if (name == null) continue;
                Double lat = coordinate(item, "mapy", 90), lng = coordinate(item, "mapx", 180);
                boolean located = lat != null && lng != null;
                items.add(new Item(name, text(item, "category"), text(item, "description"),
                        text(item, "address"), text(item, "roadAddress"),
                        PlaceEnrichmentClient.safeUrl(text(item, "link")),
                        "https://search.naver.com/search.naver?query="
                                + URLEncoder.encode(name + " " + value(text(item, "roadAddress")), StandardCharsets.UTF_8),
                        located ? lat : null, located ? lng : null, located));
                if (items.size() == display) break;
            }
            return new NaverSearchResponseDto(items.isEmpty() ? Status.EMPTY : Status.AVAILABLE, query, List.copyOf(items));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return absent(Status.UNAVAILABLE, query);
        } catch (Exception failure) {
            // Do not log API keys, URLs, search terms, or upstream response bodies.
            log.warn("place.search.unavailable cause={}", failure.getClass().getSimpleName());
            return absent(Status.UNAVAILABLE, query);
        }
    }

    private static NaverSearchResponseDto absent(Status status, String query) {
        return new NaverSearchResponseDto(status, query, List.of());
    }
    private static String value(String text) { return text == null ? "" : text; }
    private static String text(JsonNode item, String field) {
        String value = HtmlUtils.htmlUnescape(item.path(field).asText("")).replaceAll("<[^>]*>", "").strip();
        return value.isEmpty() ? null : value;
    }
    private static Double coordinate(JsonNode item, String field, int max) {
        try {
            double value = Double.parseDouble(item.path(field).asText());
            if (!Double.isFinite(value)) return null;
            if (Math.abs(value) > 180) value /= 10_000_000d;
            // The provider is a Korean local search. Missing/zero/out-of-area values cannot be mapped.
            if (field.equals("mapy")) return value >= 33 && value <= 39 ? value : null;
            return value >= 124 && value <= 132 && Math.abs(value) <= max ? value : null;
        } catch (NumberFormatException invalid) { return null; }
    }
}
