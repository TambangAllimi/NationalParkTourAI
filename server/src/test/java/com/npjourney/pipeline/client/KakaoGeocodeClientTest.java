package com.npjourney.pipeline.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.pipeline.dto.GeocodeResultDto;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

@DisplayName("KakaoGeocodeClient — 키워드 검색 → 주소 검색 순서로 좌표를 찾고, 실패·미설정은 empty")
class KakaoGeocodeClientTest {

    private static final String KEY = "test-rest-key";
    private static final String JBNU_KEYWORD = "{\"documents\":[{\"place_name\":\"전북대학교\","
            + "\"address_name\":\"전북 전주시 덕진구 금암동 664-14\",\"x\":\"127.1294\",\"y\":\"35.8468\"}]}";
    private static final String EMPTY = "{\"documents\":[]}";
    private static final String ADDRESS_HIT = "{\"documents\":[{\"address_name\":\"전북 무주군 설천면 삼공리\","
            + "\"x\":\"127.7420\",\"y\":\"35.8640\"}]}";

    private HttpServer server;
    private final Map<String, String> bodies = new ConcurrentHashMap<>();
    private final Map<String, Integer> statuses = new ConcurrentHashMap<>();
    private final List<String> calls = new CopyOnWriteArrayList<>();
    private final List<String> authorizations = new CopyOnWriteArrayList<>();

    @BeforeEach
    void startStub() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            calls.add(path + "?" + exchange.getRequestURI().getRawQuery());
            authorizations.add(exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] bytes = bodies.getOrDefault(path, EMPTY).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(statuses.getOrDefault(path, 200), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopStub() {
        server.stop(0);
    }

    private KakaoGeocodeClient client(String key, boolean enabled) {
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        return new KakaoGeocodeClient(new ExternalJsonClient(new ObjectMapper()), key, enabled, baseUrl);
    }

    @Test
    @DisplayName("키워드 검색 결과가 있으면 첫 문서의 y→lat, x→lng, 장소명을 돌려주고 주소 검색은 하지 않는다")
    void keywordHit() {
        bodies.put(KakaoGeocodeClient.KEYWORD_PATH, JBNU_KEYWORD);

        Optional<GeocodeResultDto> result = client(KEY, true).geocode("전북대학교");

        assertThat(result).contains(new GeocodeResultDto(35.8468, 127.1294, "전북대학교"));
        assertThat(calls).hasSize(1).first().asString().startsWith(KakaoGeocodeClient.KEYWORD_PATH);
        assertThat(authorizations).containsExactly("KakaoAK " + KEY);
    }

    @Test
    @DisplayName("키워드 결과가 없으면 주소 검색으로 다시 찾는다")
    void fallsBackToAddressSearch() {
        bodies.put(KakaoGeocodeClient.ADDRESS_PATH, ADDRESS_HIT);

        Optional<GeocodeResultDto> result = client(KEY, true).geocode("무주군 설천면 삼공리");

        assertThat(result).contains(new GeocodeResultDto(35.8640, 127.7420, "전북 무주군 설천면 삼공리"));
        assertThat(calls).extracting(call -> call.substring(0, call.indexOf('?')))
                .containsExactly(KakaoGeocodeClient.KEYWORD_PATH, KakaoGeocodeClient.ADDRESS_PATH);
    }

    @Test
    @DisplayName("요청 query 는 입력을 앞뒤 공백 없이 UTF-8 로 인코딩하고 1건만 요청한다")
    void encodesQueryAndAsksForOneResult() {
        bodies.put(KakaoGeocodeClient.KEYWORD_PATH, JBNU_KEYWORD);

        client(KEY, true).geocode("  전북대학교 ");

        assertThat(calls.getFirst()).contains("query=%EC%A0%84%EB%B6%81%EB%8C%80%ED%95%99%EA%B5%90").contains("size=1");
    }

    @Test
    @DisplayName("둘 다 결과가 없으면 empty")
    void bothEmpty() {
        assertThat(client(KEY, true).geocode("존재하지않는곳")).isEmpty();
    }

    @Test
    @DisplayName("카카오 오류 응답(401 등)이면 예외 없이 empty")
    void upstreamErrorIsEmpty() {
        statuses.put(KakaoGeocodeClient.KEYWORD_PATH, 401);

        assertThat(client(KEY, true).geocode("전북대학교")).isEmpty();
    }

    @Test
    @DisplayName("좌표가 숫자가 아니면 empty")
    void malformedCoordinatesAreEmpty() {
        bodies.put(KakaoGeocodeClient.KEYWORD_PATH, "{\"documents\":[{\"place_name\":\"x\",\"x\":\"abc\",\"y\":\"\"}]}");

        assertThat(client(KEY, true).geocode("전북대학교")).isEmpty();
    }

    @Test
    @DisplayName("꺼져 있거나 키가 비었거나 입력이 비면 호출하지 않고 empty")
    void disabledBlankKeyOrBlankInputDoNotCall() {
        assertThat(client(KEY, false).geocode("전북대학교")).isEmpty();
        assertThat(client(" ", true).geocode("전북대학교")).isEmpty();
        assertThat(client(KEY, true).geocode(null)).isEmpty();
        assertThat(client(KEY, true).geocode("   ")).isEmpty();
        assertThat(calls).isEmpty();
    }
}
