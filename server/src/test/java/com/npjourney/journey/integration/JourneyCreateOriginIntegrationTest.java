package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.GeocodeResultDto;
import com.npjourney.pipeline.orchestration.LogCapture;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

@DisplayName("JRN-01 출발지 체인 (통합: Geocode 스텁, 실제 DB)")
class JourneyCreateOriginIntegrationTest extends JourneyIntegrationSupport {

	private static final double EPSILON = 1e-9;
	private static final String SECRET_NAME = "비밀출발지-7f3a";
	private static final String SECRET_LAT = "35.84712";
	private static final String SECRET_LNG = "127.13456";

	/** 사용자·세션을 만들고 JRN-01 을 호출해 201 을 확인한 뒤 저장된 journey 행을 돌려준다. */
	private JourneyRow createAndLoad(SessionRow row) throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), row);
		String journeyId = createJourneyData(owner, sessionId).get("journeyId").stringValue();
		return journeyRow(journeyId);
	}

	private static void assertOrigin(JourneyRow journey, double lat, double lng, String name) {
		assertThat(journey.originLat()).isCloseTo(lat, within(EPSILON));
		assertThat(journey.originLng()).isCloseTo(lng, within(EPSILON));
		assertThat(journey.originName()).isEqualTo(name);
	}

	@Test
	@DisplayName("AC-D1 세션 좌표가 있으면 Geocode 호출 0회, origin_lat/lng = 세션 좌표, origin_name = departure_point")
	void usesSessionCoordinatesWithoutGeocoding() throws Exception {
		JourneyRow journey = createAndLoad(SessionRow.full());

		assertOrigin(journey, 35.847, 127.13, ORIGIN_NAME);
		assertThat(geocodeClient.log().count()).isZero();
	}

	@Test
	@DisplayName("AC-D2 좌표 NULL + 문자열 → geocode 1회(인자 \"전주시 덕진구\"), empty 면 내장산 대표 좌표(35.4880,126.8860), origin_name = 문자열")
	void geocodeEmptyFallsBackToNaejangsanAnchor() throws Exception {
		JourneyRow journey = createAndLoad(SessionRow.full().withCoordinates(null, null));

		assertOrigin(journey, 35.4880, 126.8860, ORIGIN_NAME);
		assertThat(geocodeClient.log().calls()).extracting(JourneyPortStubs.PortCall::argument)
				.containsExactly(ORIGIN_NAME);
	}

	@Test
	@DisplayName("AC-D2 DEOGYUSAN 세션이면 덕유산 대표 좌표(35.8640,127.7420)")
	void geocodeEmptyFallsBackToDeogyusanAnchor() throws Exception {
		JourneyRow journey = createAndLoad(SessionRow.full().withRegion("덕유산").withCoordinates(null, null));

		assertOrigin(journey, 35.8640, 127.7420, ORIGIN_NAME);
		assertThat(geocodeClient.log().count()).isEqualTo(1);
	}

	@Test
	@DisplayName("AC-D3 좌표도 문자열도 NULL → Geocode 호출 0회, 대표 좌표, origin_name = 내장산 국립공원")
	void nullTextUsesRegionAnchor() throws Exception {
		JourneyRow journey = createAndLoad(SessionRow.full().withCoordinates(null, null).withDeparturePoint(null));

		assertOrigin(journey, 35.4880, 126.8860, "내장산 국립공원");
		assertThat(geocodeClient.log().count()).isZero();
	}

	@Test
	@DisplayName("AC-D3 문자열이 공백(\"   \") 이면 NULL 과 같다: 호출 0회, 대표 이름")
	void blankTextUsesRegionAnchor() throws Exception {
		JourneyRow journey = createAndLoad(SessionRow.full().withCoordinates(null, null).withDeparturePoint("   "));

		assertOrigin(journey, 35.4880, 126.8860, "내장산 국립공원");
		assertThat(geocodeClient.log().count()).isZero();
	}

	@Test
	@DisplayName("AC-D3 DEOGYUSAN 은 덕유산 국립공원")
	void deogyusanAnchorName() throws Exception {
		JourneyRow journey = createAndLoad(
				SessionRow.full().withRegion("덕유산").withCoordinates(null, null).withDeparturePoint(null));

		assertOrigin(journey, 35.8640, 127.7420, "덕유산 국립공원");
	}

	@Test
	@DisplayName("AC-D4 Geocode 값 사용: 스텁이 (35.6,126.9,\"임의 주소\") → origin=(35.6,126.9), origin_name=입력 문자열(matchedAddress 아님), 호출 인자=입력 문자열, 201")
	void usesGeocodeResult() throws Exception {
		geocodeClient.respondWith(new GeocodeResultDto(35.6, 126.9, "임의 주소"));

		JourneyRow journey = createAndLoad(SessionRow.full().withCoordinates(null, null));

		assertOrigin(journey, 35.6, 126.9, ORIGIN_NAME);
		assertThat(geocodeClient.log().calls()).extracting(JourneyPortStubs.PortCall::argument)
				.containsExactly(ORIGIN_NAME);
	}

	@Test
	@DisplayName("AC-D5 lat 만 있고 lng NULL + 문자열 있음 → 좌표 없음 취급(D2 경로: geocode 1회, 대표 좌표)")
	void latOnlyIsTreatedAsMissingWithText() throws Exception {
		JourneyRow journey = createAndLoad(SessionRow.full().withCoordinates(35.8, null));

		assertOrigin(journey, 35.4880, 126.8860, ORIGIN_NAME);
		assertThat(geocodeClient.log().count()).isEqualTo(1);
	}

	@Test
	@DisplayName("AC-D5 lng 만 있고 lat NULL + 문자열 없음 → 좌표 없음 취급(D3 경로: 호출 0회, 대표 이름)")
	void lngOnlyIsTreatedAsMissingWithoutText() throws Exception {
		JourneyRow journey = createAndLoad(SessionRow.full().withCoordinates(null, 127.1).withDeparturePoint(null));

		assertOrigin(journey, 35.4880, 126.8860, "내장산 국립공원");
		assertThat(geocodeClient.log().count()).isZero();
	}

	@Test
	@DisplayName("AC-D6 좌표 있음 + 문자열 NULL → Geocode 0회, 세션 좌표, origin_name = \"출발지\"")
	void coordinatesWithoutNameUseNeutralName() throws Exception {
		JourneyRow journey = createAndLoad(SessionRow.full().withDeparturePoint(null));

		assertOrigin(journey, 35.847, 127.13, "출발지");
		assertThat(geocodeClient.log().count()).isZero();
	}

	// ---- AC-D8 개인정보 로그 금지 ----

	@Test
	@DisplayName("AC-D8 출발지 문자열·좌표가 성공·후보 없음·시간 역전 3경로의 모든 로그 이벤트(루트 로거 캡처)에 나타나지 않는다")
	void doesNotLogOriginTextOrCoordinates() throws Exception {
		Caller owner = newGuest();
		SessionRow secretRow = SessionRow.full().withDeparturePoint(SECRET_NAME).withCoordinates(35.84712, 127.13456);
		String successSession = insertSessionRow(owner.userId(), secretRow);
		String noCandidateSession = insertSessionRow(owner.userId(),
				secretRow.withRegion(null).withCoordinates(null, null));
		String reversedWindowSession = insertSessionRow(owner.userId(), secretRow.withTimes("18:00", "08:00"));

		try (LogCapture logs = LogCapture.root()) {
			ApiJson.successData(createJourney(owner, successSession), 201);
			MvcResult noCandidate = createJourney(owner, noCandidateSession);
			MvcResult reversed = createJourney(owner, reversedWindowSession);
			ApiJson.error(noCandidate, com.npjourney.pipeline.orchestration.OrchestrationFixtures.NO_CANDIDATE_CODE);
			ApiJson.error(reversed, ErrorCode.INVALID_REQUEST);

			List<ILoggingEvent> events = logs.events();
			assertThat(events).as("로그 이벤트 캡처 여부").isNotEmpty();
			assertThat(logs.fullTexts()).noneMatch(text -> text.contains(SECRET_NAME) || text.contains(SECRET_LAT)
					|| text.contains(SECRET_LNG));
		}
	}
}
