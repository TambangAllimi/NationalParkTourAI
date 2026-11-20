package com.npjourney.pipeline.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

@DisplayName("KakaoDirectionsClient — 카카오모빌리티 자동차 길찾기, 실패·미설정은 empty, 30분 캐시")
class KakaoDirectionsClientTest {

	private static final String KEY = "test-route-key";
	private static final GeoPointDto FROM = new GeoPointDto(35.8457, 127.1296);
	private static final GeoPointDto TO = new GeoPointDto(35.8896, 127.7320);
	private static final String OK = "{\"routes\":[{\"result_code\":0,\"result_msg\":\"길찾기 성공\","
			+ "\"summary\":{\"distance\":77600,\"duration\":5201}}]}";
	private static final String NO_ROAD = "{\"routes\":[{\"result_code\":103,\"result_msg\":\"도로 없음\"}]}";

	private HttpServer server;
	private final AtomicReference<String> body = new AtomicReference<>(OK);
	private final AtomicInteger status = new AtomicInteger(200);
	private final List<String> queries = new CopyOnWriteArrayList<>();
	private final List<String> authorizations = new CopyOnWriteArrayList<>();
	private final MutableClock clock = new MutableClock(Instant.parse("2026-11-20T03:00:00Z"));

	private static final class MutableClock extends Clock {
		private Instant now;

		MutableClock(Instant now) {
			this.now = now;
		}

		void advance(Duration duration) {
			now = now.plus(duration);
		}

		@Override
		public ZoneOffset getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(java.time.ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}
	}

	@BeforeEach
	void startStub() throws IOException {
		server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		server.createContext("/", exchange -> {
			queries.add(exchange.getRequestURI().getPath() + "?" + exchange.getRequestURI().getRawQuery());
			authorizations.add(exchange.getRequestHeaders().getFirst("Authorization"));
			byte[] bytes = body.get().getBytes(StandardCharsets.UTF_8);
			exchange.sendResponseHeaders(status.get(), bytes.length);
			exchange.getResponseBody().write(bytes);
			exchange.close();
		});
		server.start();
	}

	@AfterEach
	void stopStub() {
		server.stop(0);
	}

	private KakaoDirectionsClient client(String key, boolean enabled) {
		String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
		return new KakaoDirectionsClient(new ExternalJsonClient(new ObjectMapper()), clock, key, enabled, baseUrl);
	}

	@Test
	@DisplayName("성공: 초→분 올림, 거리 m, estimated=false. 요청은 lng,lat 순서와 KakaoAK 인증")
	void success() {
		assertThat(client(KEY, true).drive(FROM, TO)).contains(new RouteResultDto(87, 77_600, false));
		assertThat(queries).singleElement().asString().startsWith(KakaoDirectionsClient.DIRECTIONS_PATH)
				.contains("origin=127.1296%2C35.8457").contains("destination=127.732%2C35.8896");
		assertThat(authorizations).containsExactly("KakaoAK " + KEY);
	}

	@Test
	@DisplayName("result_code 가 0 이 아니면(도로 없음 등) empty")
	void routeNotFound() {
		body.set(NO_ROAD);

		assertThat(client(KEY, true).drive(FROM, TO)).isEmpty();
	}

	@Test
	@DisplayName("HTTP 오류면 예외 없이 empty")
	void httpError() {
		status.set(401);

		assertThat(client(KEY, true).drive(FROM, TO)).isEmpty();
	}

	@Test
	@DisplayName("꺼져 있거나 키가 비면 호출하지 않는다")
	void disabledOrBlankKey() {
		assertThat(client(KEY, false).drive(FROM, TO)).isEmpty();
		assertThat(client("  ", true).drive(FROM, TO)).isEmpty();
		assertThat(queries).isEmpty();
	}

	@Test
	@DisplayName("같은 구간은 30분 동안 캐시하고, 지나면 다시 호출한다")
	void cachesForThirtyMinutes() {
		KakaoDirectionsClient client = client(KEY, true);

		client.drive(FROM, TO);
		client.drive(FROM, TO);
		clock.advance(Duration.ofMinutes(29));
		client.drive(FROM, TO);
		assertThat(queries).hasSize(1);

		clock.advance(Duration.ofMinutes(2));
		assertThat(client.drive(FROM, TO)).isPresent();
		assertThat(queries).hasSize(2);
	}
}
