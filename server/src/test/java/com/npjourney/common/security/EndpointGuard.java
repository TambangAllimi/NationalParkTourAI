package com.npjourney.common.security;

import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * 컨트롤러 엔드포인트 열거와 표 대조(AC-MG-W1). 열거 대상은 {@code com.npjourney} 아래 {@code ..controller} 패키지의
 * 핸들러뿐이다(Spring 내장 BasicErrorController·Actuator·테스트 전용 probe 는 제외). 비교 로직은 Spring 없이 단위 테스트로
 * 검증한다(표에서 한 행을 빼면 가드가 그 키를 보고하는지).
 */
final class EndpointGuard {

	private static final String APPLICATION_ROOT = "com.npjourney.";
	private static final String CONTROLLER_PACKAGE_SUFFIX = ".controller";

	private EndpointGuard() {
	}

	/** 열거한 키 집합과 표 키 집합의 양방향 차이. */
	record Difference(SortedSet<String> notInTable, SortedSet<String> notInCode) {

		boolean isEmpty() {
			return notInTable.isEmpty() && notInCode.isEmpty();
		}
	}

	static Difference compare(Set<String> enumerated, Set<String> tableKeys) {
		SortedSet<String> notInTable = new TreeSet<>(enumerated);
		notInTable.removeAll(tableKeys);
		SortedSet<String> notInCode = new TreeSet<>(tableKeys);
		notInCode.removeAll(enumerated);
		return new Difference(notInTable, notInCode);
	}

	/** 컨텍스트의 모든 RequestMappingHandlerMapping 에서 애플리케이션 컨트롤러 엔드포인트를 {@code "METHOD /path"} 로 모은다. */
	static SortedSet<String> enumerate(ApplicationContext context) {
		SortedSet<String> keys = new TreeSet<>();
		for (RequestMappingHandlerMapping mapping : context.getBeansOfType(RequestMappingHandlerMapping.class).values()) {
			mapping.getHandlerMethods().forEach((info, handler) -> {
				if (isApplicationController(handler)) {
					keys.addAll(keysOf(info));
				}
			});
		}
		return keys;
	}

	static boolean isApplicationController(HandlerMethod handler) {
		Class<?> type = handler.getBeanType();
		return type.getName().startsWith(APPLICATION_ROOT) && type.getPackageName().endsWith(CONTROLLER_PACKAGE_SUFFIX);
	}

	/** 메서드 조건이 비어 있으면 ANY 로 표기해 표에 없는 키로 드러나게 한다. */
	private static Set<String> keysOf(RequestMappingInfo info) {
		Set<String> keys = new TreeSet<>();
		Set<String> methods = new TreeSet<>(
				info.getMethodsCondition().getMethods().stream().map(RequestMethod::name).toList());
		if (methods.isEmpty()) {
			methods.add("ANY");
		}
		if (info.getPathPatternsCondition() == null) {
			throw new IllegalStateException("경로 패턴 조건이 없는 매핑: " + info);
		}
		for (String method : methods) {
			for (String pattern : info.getPathPatternsCondition().getPatternValues()) {
				keys.add(method + " " + pattern);
			}
		}
		return keys;
	}
}
