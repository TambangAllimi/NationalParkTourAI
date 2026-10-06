package com.npjourney.auth.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.exception.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 응답이 ApiResultDto 형식인지, docs/contracts 의 키 집합과 같은지 확인하는 도우미. */
public final class ApiJson {

	private static final JsonMapper MAPPER = JsonMapper.builder().build();
	private static final Path CONTRACT_DIR = Path.of("..", "docs", "contracts");
	private static final Set<String> ENVELOPE_KEYS = Set.of("success", "data", "error");

	private ApiJson() {
	}

	public static JsonNode parse(String json) {
		return MAPPER.readTree(json);
	}

	public static String bodyText(MvcResult result) {
		return bodyText(result.getResponse());
	}

	public static String bodyText(MockHttpServletResponse response) {
		try {
			return response.getContentAsString(StandardCharsets.UTF_8);
		}
		catch (java.io.UnsupportedEncodingException e) {
			throw new IllegalStateException(e);
		}
	}

	public static JsonNode body(MvcResult result) {
		return parse(bodyText(result));
	}

	public static Set<String> keys(JsonNode node) {
		return new TreeSet<>(node.propertyNames());
	}

	/** docs/contracts/{file} 을 읽는다. 테스트 작업 디렉터리는 server/ 이다. */
	public static JsonNode contract(String file) {
		return MAPPER.readTree(CONTRACT_DIR.resolve(file));
	}

	/** 계약 JSON 에서 jsonPointer 위치 객체의 키 집합(예: "/responses/201/data"). */
	public static Set<String> contractKeys(String file, String jsonPointer) {
		JsonNode node = contract(file).at(jsonPointer);
		assertThat(node.isObject()).as("계약 %s %s", file, jsonPointer).isTrue();
		return keys(node);
	}

	/** 성공 응답: 상태 코드, 래퍼 형식(success=true, error=null)을 확인하고 data 를 돌려준다. */
	public static JsonNode successData(MvcResult result, int expectedStatus) {
		assertThat(result.getResponse().getStatus()).as("HTTP 상태: %s", bodyText(result)).isEqualTo(expectedStatus);
		JsonNode root = body(result);
		assertThat(keys(root)).isEqualTo(new TreeSet<>(ENVELOPE_KEYS));
		assertThat(root.get("success").booleanValue()).isTrue();
		assertThat(root.get("error").isNull()).isTrue();
		return root.get("data");
	}

	/** 오류 응답: 상태 코드는 ErrorCode 와 같고 JSON 래퍼(success=false, data=null, error{code,message})여야 한다. */
	public static JsonNode error(MvcResult result, ErrorCode expected) {
		assertThat(result.getResponse().getStatus()).as("HTTP 상태: %s", bodyText(result))
				.isEqualTo(expected.status().value());
		assertThat(result.getResponse().getContentType()).isNotNull();
		assertThat(MediaType.parseMediaType(result.getResponse().getContentType()).isCompatibleWith(MediaType.APPLICATION_JSON))
				.as("Content-Type: %s", result.getResponse().getContentType()).isTrue();
		JsonNode root = body(result);
		assertThat(keys(root)).isEqualTo(new TreeSet<>(ENVELOPE_KEYS));
		assertThat(root.get("success").booleanValue()).isFalse();
		assertThat(root.get("data").isNull()).isTrue();
		JsonNode error = root.get("error");
		assertThat(keys(error)).containsExactly("code", "message");
		assertThat(error.get("code").stringValue()).isEqualTo(expected.name());
		return error;
	}

	/** 오류 응답이면서 message 가 ErrorCode 기본 메시지와 같다(내부 사유를 노출하지 않는다). */
	public static void errorWithDefaultMessage(MvcResult result, ErrorCode expected) {
		JsonNode error = error(result, expected);
		assertThat(error.get("message").stringValue()).isEqualTo(expected.defaultMessage());
	}
}
