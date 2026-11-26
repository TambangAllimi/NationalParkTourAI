package com.npjourney.pipeline.client;

import com.npjourney.pipeline.dto.GeocodeResultDto;
import com.npjourney.pipeline.port.GeocodeClient;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * GeocodeClient 실구현(카카오 로컬 API). 출발지 입력은 "전북대학교"처럼 장소 이름이 많아 키워드 검색을 먼저 하고,
 * 결과가 없으면 주소 검색으로 다시 찾는다. 꺼져 있거나 키가 없거나 호출이 실패하면 예외 없이 empty 를 돌려주고,
 * 호출자는 권역 대표 좌표로 대체한다. 주소 원문·키·응답 본문은 로그에 남기지 않는다.
 */
@Slf4j
@Component
@Profile("!fake")
public class KakaoGeocodeClient implements GeocodeClient {

    static final String KEYWORD_PATH = "/v2/local/search/keyword.json";
    static final String ADDRESS_PATH = "/v2/local/search/address.json";
    private static final String AUTH_SCHEME = "KakaoAK ";
    private static final String FIRST_ONLY = "1";

    private final ExternalJsonClient http;
    private final String key;
    private final boolean enabled;
    private final String baseUrl;

    public KakaoGeocodeClient(ExternalJsonClient http,
            @Value("${app.geocode.api-key:}") String key,
            @Value("${app.geocode.enabled:false}") boolean enabled,
            @Value("${app.geocode.base-url:https://dapi.kakao.com}") String baseUrl) {
        this.http = http;
        this.key = key == null ? "" : key.strip();
        this.enabled = enabled;
        this.baseUrl = baseUrl;
    }

    @Override
    public Optional<GeocodeResultDto> geocode(String address) {
        if (!enabled || key.isEmpty() || address == null || address.isBlank()) {
            return Optional.empty();
        }
        String query = address.strip();
        try {
            Optional<GeocodeResultDto> byKeyword = search(KEYWORD_PATH, query, "place_name");
            return byKeyword.isPresent() ? byKeyword : search(ADDRESS_PATH, query, "address_name");
        }
        catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
        catch (Exception failure) {
            // 예외 메시지에 주소가 들어 있을 수 있어 실패 종류만 남긴다.
            log.warn("geocode.unavailable cause={}", failure.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    /** 첫 문서의 y→lat, x→lng. 문서가 없거나 좌표가 숫자가 아니면 empty. */
    private Optional<GeocodeResultDto> search(String path, String query, String nameField) throws Exception {
        JsonNode documents = http.get(baseUrl + path, Map.of("query", query, "size", FIRST_ONLY),
                Map.of("Authorization", AUTH_SCHEME + key)).path("documents");
        if (!documents.isArray() || documents.isEmpty()) {
            return Optional.empty();
        }
        JsonNode first = documents.get(0);
        Optional<Double> lat = number(first.path("y").asString(""));
        Optional<Double> lng = number(first.path("x").asString(""));
        if (lat.isEmpty() || lng.isEmpty()) {
            return Optional.empty();
        }
        String name = first.path(nameField).asString("");
        return Optional.of(new GeocodeResultDto(lat.get(), lng.get(), name.isBlank() ? null : name));
    }

    private static Optional<Double> number(String text) {
        try {
            return Optional.of(Double.parseDouble(text));
        }
        catch (NumberFormatException notNumber) {
            return Optional.empty();
        }
    }
}
