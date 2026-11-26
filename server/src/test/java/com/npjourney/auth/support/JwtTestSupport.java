package com.npjourney.auth.support;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.stream.Stream;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.params.provider.Arguments;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * 테스트가 직접 만드는 토큰·인코더·디코더. 서버의 JwtEncoder/JwtDecoder 빈(A-1 의 임시 빈 포함)에 의존하지 않으므로
 * 구현이 바뀌어도 같은 코드로 정상·만료·위조 토큰을 만들 수 있다.
 */
public final class JwtTestSupport {

	/** src/test/resources/config/application.yml 의 app.jwt.secret 과 같은 값(JwtTestSecretConfigTest 가 확인한다). */
	public static final String SECRET = "test-only-dummy-secret-not-a-real-key-0123456789";

	/** 위조 토큰 서명용. SECRET 과 다른 32바이트 이상의 값. */
	public static final String OTHER_SECRET = "another-dummy-secret-for-forgery-tests-0123456789";

	/** 메인 application.yml 의 app.jwt.access-token-ttl-minutes. */
	public static final long TTL_MINUTES = 120;

	private static final Base64.Encoder BASE64_URL = Base64.getUrlEncoder().withoutPadding();
	private static final Base64.Decoder BASE64_URL_DECODER = Base64.getUrlDecoder();

	private JwtTestSupport() {
	}

	public static SecretKey key(String secret) {
		return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
	}

	public static JwtEncoder encoder(String secret) {
		return NimbusJwtEncoder.withSecretKey(key(secret)).build();
	}

	/** 서버와 같은 규칙(HS256 고정, 만료 시계 오차는 기본값)의 테스트용 디코더. 서버의 디코더 빈을 대신한다. */
	public static JwtDecoder decoder(String secret) {
		return NimbusJwtDecoder.withSecretKey(key(secret)).macAlgorithm(MacAlgorithm.HS256).build();
	}

	/** 만료 검사 등 모든 검증을 끄고 서명만 확인해 claim 을 읽는 디코더(과거 시각 Clock 으로 만든 토큰의 내용 확인용). */
	public static JwtDecoder claimsReader(String secret) {
		NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key(secret)).macAlgorithm(MacAlgorithm.HS256).build();
		decoder.setJwtValidator(token -> OAuth2TokenValidatorResult.success());
		return decoder;
	}

	/** 테스트 secret 으로 서명한 Spring 컨텍스트 밖의 토큰을 디코드한다(컨텍스트가 발급한 토큰의 내용 확인용). */
	public static Jwt decode(String token) {
		return decoder(SECRET).decode(token);
	}

	public static String token(String secret, String userId, boolean guest, Instant issuedAt, Instant expiresAt) {
		JwtClaimsSet claims = JwtClaimsSet.builder()
				.subject(userId)
				.claim("guest", guest)
				.issuedAt(issuedAt)
				.expiresAt(expiresAt)
				.build();
		JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
		return encoder(secret).encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
	}

	/** 정상 토큰(TTL 만큼 유효). */
	public static String validToken(String userId, boolean guest) {
		Instant now = Instant.now();
		return token(SECRET, userId, guest, now, now.plusSeconds(TTL_MINUTES * 60));
	}

	/** exp 가 1초 전인 만료 토큰. */
	public static String expiredToken(String userId, boolean guest) {
		Instant now = Instant.now();
		return token(SECRET, userId, guest, now.minusSeconds(TTL_MINUTES * 60), now.minusSeconds(1));
	}

	public static String bearer(String token) {
		return "Bearer " + token;
	}

	/** 다른 키로 서명한 토큰. */
	public static String tokenSignedWithOtherKey(String userId, boolean guest) {
		Instant now = Instant.now();
		return token(OTHER_SECRET, userId, guest, now, now.plusSeconds(TTL_MINUTES * 60));
	}

	/** 서버 키 바이트로 서명했지만 alg 가 HS512 인 토큰(알고리즘 고정 확인). */
	public static String hs512Token(String userId, boolean guest) {
		String header = "{\"alg\":\"HS512\",\"typ\":\"JWT\"}";
		return signManually(header, payloadJson(userId, guest), "HmacSHA512");
	}

	/** 서명이 비어 있는 alg=none 토큰. */
	public static String algNoneToken(String userId, boolean guest) {
		String header = "{\"alg\":\"none\",\"typ\":\"JWT\"}";
		return encodeSegment(header) + "." + encodeSegment(payloadJson(userId, guest)) + ".";
	}

	/** 정상 토큰의 payload(sub)만 바꾸고 서명은 그대로 둔 토큰. */
	public static String tokenWithTamperedSubject(String validToken, String newUserId) {
		String[] parts = validToken.split("\\.");
		String payload = new String(BASE64_URL_DECODER.decode(parts[1]), StandardCharsets.UTF_8);
		int start = payload.indexOf("\"sub\":\"") + "\"sub\":\"".length();
		int end = payload.indexOf('"', start);
		String tampered = payload.substring(0, start) + newUserId + payload.substring(end);
		return parts[0] + "." + encodeSegment(tampered) + "." + parts[2];
	}

	/** 정상 토큰의 서명 중간 문자 하나를 바꾼 토큰(마지막 문자는 패딩 비트라 피한다). */
	public static String tokenWithTamperedSignature(String validToken) {
		String[] parts = validToken.split("\\.");
		char[] signature = parts[2].toCharArray();
		signature[10] = signature[10] == 'A' ? 'B' : 'A';
		return parts[0] + "." + parts[1] + "." + new String(signature);
	}

	/**
	 * 401 이어야 하는 위조·형식 오류 토큰 모음. {@code @MethodSource} 로 쓴다.
	 * 인자: 설명, 토큰.
	 */
	public static Stream<Arguments> invalidTokens() {
		String victim = "victim-user-id";
		String valid = validToken(victim, true);
		return Stream.of(
				Arguments.of("다른 키로 서명", tokenSignedWithOtherKey(victim, true)),
				Arguments.of("alg=none", algNoneToken(victim, true)),
				Arguments.of("HS512 로 서명", hs512Token(victim, true)),
				Arguments.of("payload(sub) 변조", tokenWithTamperedSubject(valid, "someone-else")),
				Arguments.of("서명 일부 변조", tokenWithTamperedSignature(valid)),
				Arguments.of("형식이 깨진 문자열", "not-a-jwt"),
				Arguments.of("세 조각이지만 JWT 가 아님", "aaa.bbb.ccc"));
	}

	/** 만료 토큰과 위조 토큰 전부. 공개 경로에서는 무시되고 보호 경로·signup 에서는 401 이어야 한다. */
	public static Stream<Arguments> expiredAndInvalidTokens() {
		return Stream.concat(
				Stream.of(Arguments.of("만료(exp 1초 전)", expiredToken("victim-user-id", true))),
				invalidTokens());
	}

	private static String payloadJson(String userId, boolean guest) {
		long now = Instant.now().getEpochSecond();
		return "{\"sub\":\"" + userId + "\",\"guest\":" + guest + ",\"iat\":" + now + ",\"exp\":" + (now + TTL_MINUTES * 60) + "}";
	}

	private static String signManually(String headerJson, String payloadJson, String macAlgorithm) {
		String signingInput = encodeSegment(headerJson) + "." + encodeSegment(payloadJson);
		try {
			Mac mac = Mac.getInstance(macAlgorithm);
			mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), macAlgorithm));
			byte[] signature = mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
			return signingInput + "." + BASE64_URL.encodeToString(signature);
		}
		catch (java.security.GeneralSecurityException e) {
			throw new IllegalStateException("테스트 토큰 서명에 실패했습니다.", e);
		}
	}

	private static String encodeSegment(String json) {
		return BASE64_URL.encodeToString(json.getBytes(StandardCharsets.UTF_8));
	}
}
