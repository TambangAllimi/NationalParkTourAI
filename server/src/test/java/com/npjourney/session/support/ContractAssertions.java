package com.npjourney.session.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/** 응답을 docs/contracts 의 계약 JSON 과 비교한다. */
public final class ContractAssertions {

	private ContractAssertions() {
	}

	/**
	 * 객체는 키 집합이 같고, 배열은 길이가 같으며 원소마다 같은 모양이어야 한다(값은 비교하지 않는다).
	 * 한쪽이 null 이면 모양을 비교하지 않는다.
	 */
	public static void assertSameShape(JsonNode actual, JsonNode expected, String path) {
		if (actual.isNull() || expected.isNull()) {
			return;
		}
		if (expected.isObject()) {
			assertThat(actual.isObject()).as("%s 는 객체여야 한다", path).isTrue();
			assertThat(ApiJson.keys(actual)).as("%s 키 집합", path).isEqualTo(ApiJson.keys(expected));
			for (String key : ApiJson.keys(expected)) {
				assertSameShape(actual.get(key), expected.get(key), path + "." + key);
			}
			return;
		}
		if (expected.isArray()) {
			assertThat(actual.isArray()).as("%s 는 배열이어야 한다", path).isTrue();
			assertThat(actual.size()).as("%s 길이", path).isEqualTo(expected.size());
			for (int i = 0; i < expected.size(); i++) {
				assertSameShape(actual.get(i), expected.get(i), path + "[" + i + "]");
			}
		}
	}

	/**
	 * 오류 응답이 계약의 오류 항목(예: "/responses/404/themeNotFound")과 code·message 까지 같다.
	 * 상태 코드와 래퍼 형식은 ApiJson.error 가 확인한다.
	 */
	public static void assertContractError(MvcResult result, ErrorCode expected, String contractFile,
			String jsonPointer) {
		JsonNode error = ApiJson.error(result, expected);
		JsonNode contractError = ApiJson.contract(contractFile).at(jsonPointer + "/error");
		assertThat(error.get("code").stringValue()).isEqualTo(contractError.get("code").stringValue());
		assertThat(error.get("message").stringValue()).isEqualTo(contractError.get("message").stringValue());
	}

	/** 응답 본문에 토큰·다른 사용자 ID·스택트레이스가 없다(AC-E6). */
	public static void assertNoLeak(MvcResult result, String... forbiddenStrings) {
		String body = ApiJson.bodyText(result);
		for (String forbidden : forbiddenStrings) {
			assertThat(body).doesNotContain(forbidden);
		}
		assertThat(body).doesNotContain("Exception").doesNotContain("\tat ").doesNotContain("com.npjourney.");
	}
}
