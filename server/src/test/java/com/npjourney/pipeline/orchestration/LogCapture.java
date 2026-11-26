package com.npjourney.pipeline.orchestration;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.core.read.ListAppender;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.LoggerFactory;

/** 테스트 중 로그 이벤트를 모으는 도우미. close() 에서 appender 를 떼어 다른 테스트에 번지지 않게 한다. */
public final class LogCapture implements AutoCloseable {

	private final Logger logger;
	private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

	private LogCapture(Logger logger) {
		this.logger = logger;
		appender.start();
		logger.addAppender(appender);
	}

	/** 해당 클래스 이름의 로거에 붙는다. */
	public static LogCapture of(Class<?> type) {
		return new LogCapture((Logger) LoggerFactory.getLogger(type));
	}

	/** 루트 로거에 붙어 모든 로거의 이벤트를 모은다. */
	public static LogCapture root() {
		return new LogCapture((Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME));
	}

	public List<ILoggingEvent> events() {
		return List.copyOf(appender.list);
	}

	/** 완성된 메시지 문자열 목록. */
	public List<String> messages() {
		return events().stream().map(ILoggingEvent::getFormattedMessage).toList();
	}

	/** 메시지 + 인자 + 예외 메시지를 모두 이은 문자열(민감값 검색용). */
	public List<String> fullTexts() {
		return events().stream().map(LogCapture::fullText).toList();
	}

	private static String fullText(ILoggingEvent event) {
		StringBuilder text = new StringBuilder(event.getFormattedMessage());
		Object[] arguments = event.getArgumentArray();
		if (arguments != null) {
			for (Object argument : arguments) {
				text.append(' ').append(argument);
			}
		}
		for (IThrowableProxy throwable = event.getThrowableProxy(); throwable != null; throwable = throwable.getCause()) {
			text.append(' ').append(throwable.getMessage());
		}
		return text.toString();
	}

	/** 메시지에 fragment 가 들어 있는 이벤트만. */
	public List<ILoggingEvent> eventsContaining(String fragment) {
		List<ILoggingEvent> matched = new ArrayList<>();
		for (ILoggingEvent event : events()) {
			if (event.getFormattedMessage().contains(fragment)) {
				matched.add(event);
			}
		}
		return matched;
	}

	@Override
	public void close() {
		logger.detachAppender(appender);
		appender.stop();
	}
}
